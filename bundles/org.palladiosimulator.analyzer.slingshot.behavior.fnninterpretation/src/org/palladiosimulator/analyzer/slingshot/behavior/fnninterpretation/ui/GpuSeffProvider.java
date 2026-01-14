package org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui;


import java.util.List;

import javax.inject.Inject;

import org.apache.log4j.Logger;
import org.eclipse.emf.ecore.EObject;
import org.palladiosimulator.analyzer.slingshot.core.extension.ModelProvider;
import org.palladiosimulator.analyzer.slingshot.core.extension.PCMResourceSetPartitionProvider;

import gpu_resource.GPUSpecificationRepository;
import gpu_resource.Gpu_resourcePackage;
import gpu_seff.GpuWorkloadActionRepository;
import gpu_seff.Gpu_seffPackage;

public class GpuSeffProvider implements ModelProvider<GpuWorkloadActionRepository> {

	private static final Logger LOGGER = Logger.getLogger(GpuSeffProvider.class);

	private final PCMResourceSetPartitionProvider provider;
	
	@Inject
	public GpuSeffProvider(final PCMResourceSetPartitionProvider provider) {
		this.provider = provider;
	}
	
	@Override
	public GpuWorkloadActionRepository get() {
		final List<EObject> models = provider.get().getElement(Gpu_seffPackage.eINSTANCE.getGpuWorkloadActionRepository());
		if (models.size() == 0) {
			LOGGER.warn("No Gpu SEFF model provided.");
			return null;
		}
		
		return (GpuWorkloadActionRepository) models.get(0);
	}
	
}
