package io.github.benitoalba.backupmonitor;

import io.prometheus.metrics.core.metrics.Counter;
import io.prometheus.metrics.model.registry.MultiCollector;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import io.prometheus.metrics.model.snapshots.GaugeSnapshot;
import io.prometheus.metrics.model.snapshots.GaugeSnapshot.GaugeDataPointSnapshot;
import io.prometheus.metrics.model.snapshots.Labels;
import io.prometheus.metrics.model.snapshots.MetricSnapshots;
import java.sql.SQLException;

/**
 * The numbers that Prometheus reads from /metrics.
 *
 * <p>The gauges are read from the database at every scrape, so they are still right after a
 * restart. If the database doesn't answer, /metrics returns an error and Prometheus marks the
 * service as down, which has its own alert. Old numbers would hide the problem.
 */
public final class BackupMetrics {

    private final PrometheusRegistry registry = new PrometheusRegistry();
    private final Counter reports;

    public BackupMetrics(BackupStore store) {
        reports = Counter.builder()
                .name("backup_reports_total")
                .help("Reports received since the service started, by result.")
                .labelNames("result")
                .register(registry);
        for (String result : new String[] {"stored", "invalid", "unauthorized", "error"}) {
            reports.initLabelValues(result); // start at 0 instead of not existing
        }
        registry.register((MultiCollector) () -> readGauges(store));
    }

    public PrometheusRegistry registry() {
        return registry;
    }

    public void countReport(String result) {
        reports.labelValues(result).inc();
    }

    private static MetricSnapshots readGauges(BackupStore store) {
        var lastSuccess = gauge("backup_last_success_timestamp_seconds",
                "When the last good backup was reported, in Unix time. 0 if there has never been one.");
        var lastReportGood = gauge("backup_last_report_success",
                "1 if the last report was a good backup, 0 if it was a failure.");
        var lastSize = gauge("backup_last_size_bytes", "Size of the last good backup.");
        var usualSize = gauge("backup_usual_size_bytes",
                "Median size of up to 10 good backups before the last one. Missing with fewer than 3.");
        var lastDuration = gauge("backup_last_duration_seconds", "How long the last good backup took.");

        try {
            for (JobSummary job : store.summaries()) {
                // Not "job": Prometheus already uses that label for the name of the scrape.
                Labels labels = Labels.of("server", job.server(), "backup_job", job.job());
                lastSuccess.dataPoint(point(labels,
                        job.lastSuccessAt() == null ? 0 : job.lastSuccessAt().getEpochSecond()));
                lastReportGood.dataPoint(point(labels, job.lastReportWasGood() ? 1 : 0));
                if (job.lastSizeBytes() != null) {
                    lastSize.dataPoint(point(labels, job.lastSizeBytes()));
                    lastDuration.dataPoint(point(labels, job.lastDurationSeconds()));
                }
                if (job.usualSizeBytes() != null) {
                    usualSize.dataPoint(point(labels, job.usualSizeBytes()));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read the backups from the database", e);
        }
        return MetricSnapshots.of(
                lastSuccess.build(), lastReportGood.build(), lastSize.build(),
                usualSize.build(), lastDuration.build());
    }

    private static GaugeSnapshot.Builder gauge(String name, String help) {
        return GaugeSnapshot.builder().name(name).help(help);
    }

    private static GaugeDataPointSnapshot point(Labels labels, double value) {
        return GaugeDataPointSnapshot.builder().labels(labels).value(value).build();
    }
}
