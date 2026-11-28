package app.haven.health.sync;

import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.AggregateRecordsGroupedByPeriodResponse;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.AggregateRecordsResponse;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.LocalTimeRangeFilter;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.Record;
import android.os.OutcomeReceiver;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking wrapper around the platform Health Connect API. Must be called from a background
 * thread. Callbacks run on a private executor, so waiting here can never deadlock the UI.
 */
final class Hc {
    private static final long TIMEOUT_S = 45;
    private final HealthConnectManager m;
    private final Context ctx;
    private final ExecutorService cb = Executors.newSingleThreadExecutor();

    Hc(Context ctx) {
        this.ctx = ctx;
        this.m = ctx.getSystemService(HealthConnectManager.class);
    }

    boolean available() { return m != null; }

    boolean granted(String permission) {
        return ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    void shutdown() { cb.shutdownNow(); }

    <T extends Record> List<T> read(Class<T> type, Instant start, Instant end) throws Exception {
        List<T> out = new ArrayList<>();
        long token = -1;
        int guard = 0;
        do {
            ReadRecordsRequestUsingFilters.Builder<T> b = new ReadRecordsRequestUsingFilters.Builder<T>(type)
                    .setTimeRangeFilter(new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build())
                    .setPageSize(2000);
            if (token != -1) b.setPageToken(token);
            final ReadRecordsRequestUsingFilters<T> req = b.build();
            final Waiter<ReadRecordsResponse<T>> w = new Waiter<>();
            m.readRecords(req, cb, new OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException>() {
                @Override public void onResult(ReadRecordsResponse<T> r) { w.ok(r); }
                @Override public void onError(HealthConnectException e) { w.fail(e); }
            });
            ReadRecordsResponse<T> r = w.await();
            out.addAll(r.getRecords());
            token = r.getNextPageToken();
        } while (token != -1 && ++guard < 50);
        return out;
    }

    /** One aggregate value per local calendar day in [from, toExclusive). */
    <T> List<AggregateRecordsGroupedByPeriodResponse<T>> daily(AggregationType<T> type, LocalDate from, LocalDate toExclusive) throws Exception {
        LocalTimeRangeFilter f = new LocalTimeRangeFilter.Builder()
                .setStartTime(from.atStartOfDay())
                .setEndTime(toExclusive.atStartOfDay())
                .build();
        AggregateRecordsRequest<T> req = new AggregateRecordsRequest.Builder<T>(f).addAggregationType(type).build();
        final Waiter<List<AggregateRecordsGroupedByPeriodResponse<T>>> w = new Waiter<>();
        m.aggregateGroupByPeriod(req, Period.ofDays(1), cb,
                new OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<T>>, HealthConnectException>() {
                    @Override public void onResult(List<AggregateRecordsGroupedByPeriodResponse<T>> r) { w.ok(r); }
                    @Override public void onError(HealthConnectException e) { w.fail(e); }
                });
        return w.await();
    }

    /** Single aggregate over an instant range; null when there is no data. */
    <T> T aggregate(AggregationType<T> type, Instant start, Instant end) throws Exception {
        TimeInstantRangeFilter f = new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build();
        AggregateRecordsRequest<T> req = new AggregateRecordsRequest.Builder<T>(f).addAggregationType(type).build();
        final Waiter<AggregateRecordsResponse<T>> w = new Waiter<>();
        m.aggregate(req, cb, new OutcomeReceiver<AggregateRecordsResponse<T>, HealthConnectException>() {
            @Override public void onResult(AggregateRecordsResponse<T> r) { w.ok(r); }
            @Override public void onError(HealthConnectException e) { w.fail(e); }
        });
        return w.await().get(type);
    }

    private static final class Waiter<R> {
        private final CountDownLatch latch = new CountDownLatch(1);
        private final AtomicReference<R> value = new AtomicReference<>();
        private final AtomicReference<Exception> error = new AtomicReference<>();
        void ok(R r) { value.set(r); latch.countDown(); }
        void fail(Exception e) { error.set(e); latch.countDown(); }
        R await() throws Exception {
            if (!latch.await(TIMEOUT_S, TimeUnit.SECONDS)) throw new Exception("Health Connect did not respond");
            if (error.get() != null) throw error.get();
            return value.get();
        }
    }
}
