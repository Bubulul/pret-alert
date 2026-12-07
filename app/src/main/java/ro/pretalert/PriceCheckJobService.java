package ro.pretalert;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

/** Rulează periodic în fundal, chiar dacă aplicația e închisă. */
public class PriceCheckJobService extends JobService {
    private static final int JOB_ID = 4201;
    private volatile Thread worker;

    @Override
    public boolean onStartJob(final JobParameters params) {
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                PriceChecker.checkAll(getApplicationContext());
                jobFinished(params, false);
            }
        }, "price-check");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = worker;
        if (t != null) t.interrupt();
        return true; // reîncearcă mai târziu
    }

    /** Programează verificarea la intervalul ales (în ore). */
    public static void schedule(Context ctx) {
        int hours = getIntervalHours(ctx);
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, PriceCheckJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(hours * 3_600_000L, 30 * 60_000L)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    public static int getIntervalHours(Context ctx) {
        return settings(ctx).getInt("interval_hours", 4);
    }

    public static void setIntervalHours(Context ctx, int hours) {
        settings(ctx).edit().putInt("interval_hours", hours).apply();
        schedule(ctx);
    }

    private static SharedPreferences settings(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
