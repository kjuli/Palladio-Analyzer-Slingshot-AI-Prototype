package org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation;

import org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui.FNNModelProvider;
import org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui.GpuResourceProvider;
import org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui.GpuSeffProvider;
import org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui.ModelTabConfigurer;
import org.palladiosimulator.analyzer.slingshot.core.extension.AbstractSlingshotExtension;

import ai.AIModel;
import gpu_resource.GPUSpecificationRepository;
import gpu_seff.GpuWorkloadActionRepository;

public class FNNInterpreterModule extends AbstractSlingshotExtension {

	@Override
	protected void configure() {
		install(GpuSimulation.class);
		install(ModelTabConfigurer.class);
		
		provideModel(GpuWorkloadActionRepository.class, GpuSeffProvider.class);
		provideModel(GPUSpecificationRepository.class, GpuResourceProvider.class);
		provideModel(AIModel.class, FNNModelProvider.class);
	}

}
