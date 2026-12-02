package nl.idgis.publisher.harvester;

import java.io.Serializable;
import java.sql.Timestamp;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import akka.actor.ActorRef;
import akka.actor.ActorSystem;
import akka.actor.Props;
import akka.actor.UntypedActor;
import akka.event.Logging;
import akka.event.LoggingAdapter;

import com.typesafe.config.Config;

import nl.idgis.publisher.job.manager.messages.GetStartedHarvestJobs;
import nl.idgis.publisher.job.manager.messages.MarkJobsFailed;
import nl.idgis.publisher.job.manager.messages.StartedHarvestJobInfo;
import nl.idgis.publisher.messages.ActiveJob;
import nl.idgis.publisher.messages.ActiveJobs;
import nl.idgis.publisher.messages.GetActiveJobs;
import nl.idgis.publisher.utils.FutureUtils;
import nl.idgis.publisher.utils.TypedIterable;
import nl.idgis.publisher.utils.TypedList;

import scala.concurrent.duration.Duration;
import scala.concurrent.duration.FiniteDuration;

/**
 * Periodically finds harvest jobs whose last known state is STARTED but which
 * have no actual session running in {@link Harvester} anymore (e.g. because
 * a failure during startup went unreported, or an actor restart lost track
 * of them), and marks them FAILED. A job is only considered stuck once it has
 * been STARTED for longer than gracePeriod, to allow for the normal, brief
 * delay between a job being written as STARTED and its session actually
 * being registered.
 */
public class HarvestReconciler extends UntypedActor {

	private final LoggingAdapter log = Logging.getLogger(getContext().system(), this);

	private final ActorRef jobManager, harvester;

	private final FiniteDuration checkInterval, gracePeriod;

	private FutureUtils f;

	private static class Tick implements Serializable {

		private static final long serialVersionUID = 1823918820422590364L;

		@Override
		public String toString() {
			return "Tick []";
		}
	}

	public HarvestReconciler(ActorRef jobManager, ActorRef harvester, FiniteDuration checkInterval, FiniteDuration gracePeriod) {
		this.jobManager = jobManager;
		this.harvester = harvester;
		this.checkInterval = checkInterval;
		this.gracePeriod = gracePeriod;
	}

	public static Props props(ActorRef jobManager, ActorRef harvester, Config config) {
		FiniteDuration checkInterval = Duration.create(config.getInt("checkInterval"), TimeUnit.SECONDS);
		FiniteDuration gracePeriod = Duration.create(config.getInt("gracePeriod"), TimeUnit.SECONDS);

		return Props.create(HarvestReconciler.class, jobManager, harvester, checkInterval, gracePeriod);
	}

	@Override
	public void preStart() throws Exception {
		f = new FutureUtils(getContext());

		scheduleNext();
	}

	@Override
	public void onReceive(Object msg) throws Exception {
		if(msg instanceof Tick) {
			reconcile();
		} else {
			unhandled(msg);
		}
	}

	private void scheduleNext() {
		ActorSystem system = getContext().system();
		system.scheduler().scheduleOnce(checkInterval, getSelf(), new Tick(), system.dispatcher(), getSelf());
	}

	@SuppressWarnings("unchecked")
	private void reconcile() {
		log.debug("checking for stuck harvest jobs");

		f.collect(f.ask(jobManager, new GetStartedHarvestJobs(), TypedList.class))
			.collect(f.ask(harvester, new GetActiveJobs(), ActiveJobs.class))
			.thenApply((startedJobsRaw, activeJobs) -> {
				TypedIterable<?> startedJobs = (TypedIterable<?>)startedJobsRaw;

				Set<Integer> activeIds = new HashSet<>();
				for(ActiveJob activeJob : activeJobs.getActiveJobs()) {
					activeIds.add(activeJob.getJob().getId());
				}

				long now = System.currentTimeMillis();
				long graceMillis = gracePeriod.toMillis();

				Set<Integer> stuckIds = new HashSet<>();
				for(StartedHarvestJobInfo startedJob : startedJobs.cast(StartedHarvestJobInfo.class)) {
					if(!activeIds.contains(startedJob.getId())) {
						Timestamp startedTime = startedJob.getStartedTime();

						if(now - startedTime.getTime() >= graceMillis) {
							log.warning("harvest job stuck in STARTED state, no active session: {}", startedJob);

							stuckIds.add(startedJob.getId());
						}
					}
				}

				return stuckIds;
			}).whenComplete((stuckIds, t) -> {
				if(t != null) {
					log.error("couldn't check for stuck harvest jobs: {}", t);
				} else if(!stuckIds.isEmpty()) {
					jobManager.tell(new MarkJobsFailed(stuckIds), getSelf());
				} else {
					log.debug("no stuck harvest jobs found");
				}

				scheduleNext();
			});
	}
}
