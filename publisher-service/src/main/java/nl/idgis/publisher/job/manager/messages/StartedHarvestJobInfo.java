package nl.idgis.publisher.job.manager.messages;

import java.sql.Timestamp;

import nl.idgis.publisher.database.messages.JobInfo;
import nl.idgis.publisher.domain.job.JobType;

import com.mysema.query.annotations.QueryProjection;

public class StartedHarvestJobInfo extends JobInfo {

	private static final long serialVersionUID = 1864713073820815601L;

	private final String dataSourceId;

	private final Timestamp startedTime;

	@QueryProjection
	public StartedHarvestJobInfo(int id, String dataSourceId, Timestamp startedTime) {
		super(id, JobType.HARVEST);

		this.dataSourceId = dataSourceId;
		this.startedTime = startedTime;
	}

	public String getDataSourceId() {
		return dataSourceId;
	}

	public Timestamp getStartedTime() {
		return startedTime;
	}

	@Override
	public String toString() {
		return "StartedHarvestJobInfo [dataSourceId=" + dataSourceId + ", startedTime=" + startedTime + "]";
	}
}
