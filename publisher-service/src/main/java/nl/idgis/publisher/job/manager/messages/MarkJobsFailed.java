package nl.idgis.publisher.job.manager.messages;

import java.io.Serializable;
import java.util.Set;

public class MarkJobsFailed implements Serializable {

	private static final long serialVersionUID = 8017652261676601453L;

	private final Set<Integer> jobIds;

	public MarkJobsFailed(Set<Integer> jobIds) {
		this.jobIds = jobIds;
	}

	public Set<Integer> getJobIds() {
		return jobIds;
	}

	@Override
	public String toString() {
		return "MarkJobsFailed [jobIds=" + jobIds + "]";
	}
}
