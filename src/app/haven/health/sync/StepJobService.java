package app.haven.health.sync;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Periodic background sample of the phone's step counter. Never touches the network. */
public final class StepJobService extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    PhoneSteps.sample(getApplicationContext());
                } finally {
                    jobFinished(params, false);
                }
            }
        }, "haven-step-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true; // reschedule if the system stopped us early
    }
}
