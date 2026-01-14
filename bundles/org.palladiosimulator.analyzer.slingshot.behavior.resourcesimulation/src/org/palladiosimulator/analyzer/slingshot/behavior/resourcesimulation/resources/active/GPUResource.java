package org.palladiosimulator.analyzer.slingshot.behavior.resourcesimulation.resources.active;

import java.util.Set;

import org.palladiosimulator.analyzer.slingshot.behavior.resourcesimulation.entities.resources.ProcessingRate;
import org.palladiosimulator.analyzer.slingshot.behavior.resourcesimulation.events.AbstractJobEvent;
import org.palladiosimulator.analyzer.slingshot.behavior.resourcesimulation.events.JobInitiated;

public class GPUResource extends FCFSResource {
	
	private final long numberSm;
	private final long numberCudaPerSm;

	public GPUResource(Object type, String name, long capacity, ProcessingRate rate, final long numberSm, final long numberCudaPerSm) {
		super(type, name, capacity, rate);
		this.numberSm = numberSm;
		this.numberCudaPerSm = numberCudaPerSm;
	}
	
	@Override
	public Set<AbstractJobEvent> onJobInitiated(final JobInitiated jobInitiated) {
		if (!this.jobBelongsToResource(jobInitiated.getEntity())) {
			return Set.of();
		}
		
		final double newDemand = jobInitiated.getEntity().getDemand() / (numberSm * numberCudaPerSm);
		jobInitiated.getEntity().updateDemand(newDemand);
		
		return super.onJobInitiated(jobInitiated);
	}
}
