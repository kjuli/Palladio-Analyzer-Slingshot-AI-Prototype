package org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui;


import java.util.List;

import javax.inject.Inject;

import org.apache.log4j.Logger;
import org.eclipse.emf.ecore.EObject;
import org.palladiosimulator.analyzer.slingshot.core.extension.ModelProvider;
import org.palladiosimulator.analyzer.slingshot.core.extension.PCMResourceSetPartitionProvider;

import gpu_resource.GPUSpecificationRepository;
import gpu_resource.Gpu_resourcePackage;

public class GpuResourceProvider implements ModelProvider<GPUSpecificationRepository> {

	private static final Logger LOGGER = Logger.getLogger(GpuResourceProvider.class);

	private final PCMResourceSetPartitionProvider provider;
	
	@Inject
	public GpuResourceProvider(final PCMResourceSetPartitionProvider provider) {
		this.provider = provider;
	}
	
	@Override
	public GPUSpecificationRepository get() {
		final List<EObject> models = provider.get().getElement(Gpu_resourcePackage.eINSTANCE.getGPUSpecificationRepository());
		if (models.size() == 0) {
			LOGGER.warn("No GPU Resource model provided.");
			return null;
		}
		
		return (GPUSpecificationRepository) models.get(0);
	}
	
}
