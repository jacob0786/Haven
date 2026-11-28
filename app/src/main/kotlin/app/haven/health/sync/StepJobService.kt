package app.haven.health.sync

import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService

/**
 * Haven 1.x scheduled a persisted job under this exact class name. After updating to 2.0 the
 * job may fire once more; this cancels it for good (2.0 counts phone steps with WorkManager).
 */
class StepJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        getSystemService(JobScheduler::class.java)?.cancel(params.jobId)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
