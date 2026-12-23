package com.campus.seat;

import com.campus.seat.common.PasswordUtil;
import com.campus.seat.entity.Reservation;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.mapper.UserMapper;
import com.campus.seat.service.ReservationService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import com.campus.seat.service.DailyOccupancyBootstrapService;
import com.campus.seat.service.SeatScheduleTask;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@SpringBootTest
public class ConcurrencyBookingTest {
    @MockBean
    private DailyOccupancyBootstrapService demoBootstrap;

    @MockBean
    private SeatScheduleTask seatScheduleTask;

    @Autowired
    private ReservationService reservationService;

    @Autowired
    private ReservationMapper reservationMapper;

    @Autowired
    private UserMapper userMapper;

    /**
     * 12 线程同毫秒并发抢占同一座位同一时段压测：
     * 验证「事务外分段公平锁 + TransactionTemplate + InnoDB FOR UPDATE 行锁 + 乐观锁 version」严格实现 1 成功 / 11 拦截 / 0 超订
     */
    @Test
    public void testTwelveThreadsConcurrentGrabSameSeat() throws Exception {
        final int threads = 12;
        final Long targetSeatId = 2L; // 101-A02
        final LocalDate targetDate = LocalDate.now().plusDays(1);
        final LocalTime start = LocalTime.of(9, 0);
        final LocalTime end = LocalTime.of(11, 0);

        // 确保存在 12 个正常信用学生账号参与并发竞争
        List<Long> participantIds = ensureStudentPool(threads);

        // 不得取消测试开始前已经存在的预约
        for (Reservation r : reservationMapper.findActiveBySeatAndDate(targetSeatId, targetDate)) {
            if (r.getStartTime().isBefore(end) && r.getEndTime().isAfter(start)) {
                Assertions.fail("目标时段已有预约，测试已中止以保护原记录");
            }
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        List<Reservation> createdList = new CopyOnWriteArrayList<Reservation>();
        List<String> traceLines = Collections.synchronizedList(new ArrayList<String>());

        long t0 = System.nanoTime();
        List<Future<?>> futures = new ArrayList<Future<?>>();
        for (int i = 0; i < threads; i++) {
            final int workerIdx = i + 1;
            final Long uid = participantIds.get(i);
            futures.add(pool.submit(new Runnable() {
                @Override
                public void run() {
                    try {
                        barrier.await(10, TimeUnit.SECONDS);
                        long enterMs = (System.nanoTime() - t0) / 1_000_000L;
                        try {
                            Reservation r = reservationService.createReservation(
                                    uid, targetSeatId, targetDate, start, end, "MANUAL", "12线程并发防超订测试");
                            long doneMs = (System.nanoTime() - t0) / 1_000_000L;
                            createdList.add(r);
                            successCount.incrementAndGet();
                            traceLines.add(String.format("Worker-%02d (userId=%d) | +%dms -> +%dms | SUCCESS | reservationNo=%s",
                                    workerIdx, uid, enterMs, doneMs, r.getReservationNo()));
                        } catch (Exception bizEx) {
                            long doneMs = (System.nanoTime() - t0) / 1_000_000L;
                            rejectedCount.incrementAndGet();
                            traceLines.add(String.format("Worker-%02d (userId=%d) | +%dms -> +%dms | REJECTED | %s",
                                    workerIdx, uid, enterMs, doneMs, bizEx.getMessage()));
                        }
                    } catch (Exception e) {
                        rejectedCount.incrementAndGet();
                    }
                }
            }));
        }

        for (Future<?> f : futures) {
            f.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();

        int dbActiveOverlap = reservationMapper.countSeatOverlap(targetSeatId, targetDate, start, end, null);

        Collections.sort(traceLines);
        StringBuilder report = new StringBuilder();
        report.append("=== 12-Thread Concurrency Anti-Overbooking Test Report ===\n");
        report.append("ExecutedAt : ").append(LocalDateTime.now()).append("\n");
        report.append("TargetSeat : seatId=").append(targetSeatId).append(" (101-A02), Date=").append(targetDate)
                .append(", Slot=").append(start).append("-").append(end).append("\n");
        report.append("Summary    : threads=").append(threads)
                .append(", success=").append(successCount.get())
                .append(", rejected=").append(rejectedCount.get())
                .append(", dbActiveOverlap=").append(dbActiveOverlap).append("\n");
        report.append("----------------------------------------------------------\n");
        for (String line : traceLines) {
            report.append(line).append("\n");
        }
        System.out.println(report);

        Path logPath = Paths.get("..", "docs", "concurrency_test_12threads.log").normalize();
        if (logPath.getParent() != null) {
            Files.createDirectories(logPath.getParent());
            Files.write(logPath, report.toString().getBytes(StandardCharsets.UTF_8));
        }

        // 回滚清理压测创建的预约，保持演示库干净
        for (Reservation r : createdList) {
            reservationService.cancelReservation(r.getUserId(), r.getId(), true);
        }

        Assertions.assertEquals(1, successCount.get(), "12 线程并发争抢同一座位必须严格仅 1 人成功");
        Assertions.assertEquals(threads - 1, rejectedCount.get(), "其余 11 个并发请求必须全部被防超订机制拦截");
        Assertions.assertEquals(1, dbActiveOverlap, "清理前数据库中该时段有效占用记录必须严格等于 1");
    }

    /**
     * 验证严格前后 10 分钟现场扫码签到规则：
     * 1. 预约次日座位不允许提前扫码签到
     * 2. 不传桌面二维码凭证不允许远程签到
     * 3. 扫错其他座位的二维码凭证被拦截
     */
    @Test
    public void testStrictTenMinuteQrCheckinWindow() {
        Long studentId = 1L;
        Long seatId = 3L; // 101-A03
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalTime start = LocalTime.of(14, 0);
        LocalTime end = LocalTime.of(16, 0);

        for (Reservation r : reservationMapper.findActiveBySeatAndDate(seatId, tomorrow)) {
            if (r.getStartTime().isBefore(end) && r.getEndTime().isAfter(start)) {
                Assertions.fail("目标时段已有预约，测试已中止以保护原记录");
            }
        }
        Reservation created = reservationService.createReservation(
                studentId, seatId, tomorrow, start, end, "MANUAL", "前后10分钟扫码窗口防恶意提前签到单测");
        try {
            // 1. 禁止无码远程一键签到
            Exception noQrEx = Assertions.assertThrows(Exception.class,
                    () -> reservationService.checkIn(studentId, created.getId(), null));
            Assertions.assertTrue(noQrEx.getMessage().contains("二维码"), "无桌贴码必须拒绝：" + noQrEx.getMessage());

            // 2. 禁止扫错其他座位二维码
            Exception wrongQrEx = Assertions.assertThrows(Exception.class,
                    () -> reservationService.checkIn(studentId, created.getId(), "QR-101-A01"));
            Assertions.assertTrue(wrongQrEx.getMessage().contains("不匹配"), "错码必须拒绝：" + wrongQrEx.getMessage());

            // 3. 禁止提前超过 10 分钟（包括明天预约）扫码签到
            Exception earlyEx = Assertions.assertThrows(Exception.class,
                    () -> reservationService.checkIn(studentId, created.getId(), created.getQrToken()));
            Assertions.assertTrue(earlyEx.getMessage().contains("未到现场签到时间") || earlyEx.getMessage().contains("10 分钟"),
                    "次日预约提前签到必须被拦截：" + earlyEx.getMessage());
        } finally {
            reservationService.cancelReservation(studentId, created.getId(), true);
        }
    }

    private List<Long> ensureStudentPool(int required) {
        List<User> students = userMapper.findAll("STUDENT", null);
        List<Long> ids = new ArrayList<Long>();
        for (User u : students) {
            if (u.getStatus() != null && u.getStatus() == 1 && u.getCreditScore() >= 75) {
                ids.add(u.getId());
            }
        }
        int seq = 1;
        while (ids.size() < required) {
            String sno = String.format("2414110499%02d", seq++);
            User existing = userMapper.findByStudentNo(sno);
            if (existing == null) {
                User u = new User();
                u.setStudentNo(sno);
                u.setPasswordHash(PasswordUtil.hash("123456"));
                u.setRealName("压测同学" + seq);
                u.setCollege("计算机与人工智能学院");
                u.setMajorClass("24智能本04");
                u.setPhone("138000099" + String.format("%02d", seq));
                u.setRole("STUDENT");
                u.setCreditScore(95);
                u.setStatus(1);
                u.setPreferTags("靠窗,电源");
                userMapper.insert(u);
                ids.add(u.getId());
            } else {
                ids.add(existing.getId());
            }
        }
        return ids.subList(0, required);
    }
}
