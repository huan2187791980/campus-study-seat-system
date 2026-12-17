package com.campus.seat;

import com.campus.seat.entity.Reservation;
import com.campus.seat.mapper.ReservationMapper;
import com.campus.seat.service.ReservationService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@SpringBootTest
public class ConcurrencyBookingTest {

    @Autowired
    private ReservationService reservationService;

    @Autowired
    private ReservationMapper reservationMapper;

    /**
     * 模拟 6 名学生并发抢同一张座位同一时段，验证“分段锁 + 行级锁 + 乐观锁”严格保证仅 1 人成功、0 超订
     */
    @Test
    public void testConcurrentGrabSameSeatShouldOnlyAllowOne() throws Exception {
        Long targetSeatId = 2L; // 101-A02
        LocalDate targetDate = LocalDate.now().plusDays(1);
        LocalTime start = LocalTime.of(9, 0);
        LocalTime end = LocalTime.of(11, 0);

        // 清理可能残留的同日测试单
        for (Reservation r : reservationMapper.findActiveBySeatAndDate(targetSeatId, targetDate)) {
            if (r.getStartTime().equals(start)) {
                reservationService.cancelReservation(r.getUserId(), r.getId(), true);
            }
        }

        int threads = 6;
        Long[] userIds = {1L, 2L, 3L, 4L, 5L, 6L};
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch fire = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        List<Reservation> createdList = new CopyOnWriteArrayList<Reservation>();

        List<Future<?>> futures = new ArrayList<Future<?>>();
        for (int i = 0; i < threads; i++) {
            final Long uid = userIds[i];
            futures.add(pool.submit(new Runnable() {
                @Override
                public void run() {
                    ready.countDown();
                    try {
                        fire.await();
                        Reservation r = reservationService.createReservation(
                                uid, targetSeatId, targetDate, start, end, "MANUAL", "并发防超订压测");
                        createdList.add(r);
                        successCount.incrementAndGet();
                    } catch (Exception ex) {
                        rejectedCount.incrementAndGet();
                    }
                }
            }));
        }

        ready.await();
        fire.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        System.out.println("[ConcurrencyTest] threads=" + threads
                + ", success=" + successCount.get()
                + ", rejected=" + rejectedCount.get());

        // 清理测试产生的数据
        for (Reservation r : createdList) {
            reservationService.cancelReservation(r.getUserId(), r.getId(), true);
        }

        Assertions.assertEquals(1, successCount.get(), "同一座位同一时段并发抢座必须严格只有 1 人成功");
        Assertions.assertEquals(threads - 1, rejectedCount.get(), "其余并发请求必须被防超订机制安全拦截");
    }
}
