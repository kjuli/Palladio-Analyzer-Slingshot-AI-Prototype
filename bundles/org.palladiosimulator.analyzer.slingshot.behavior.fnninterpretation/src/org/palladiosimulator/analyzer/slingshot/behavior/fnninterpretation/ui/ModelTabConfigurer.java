package org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui;

import org.palladiosimulator.analyzer.slingshot.core.extension.SystemBehaviorExtension;
import org.palladiosimulator.analyzer.slingshot.eventdriver.annotations.Subscribe;
import org.palladiosimulator.analyzer.slingshot.eventdriver.annotations.eventcontract.OnEvent;
import org.palladiosimulator.analyzer.slingshot.ui.events.ArchitectureModelsTabBuilderStarted;
import org.palladiosimulator.analyzer.slingshot.workflow.events.WorkflowLaunchConfigurationBuilderInitialized;

import ai.AIModel;
import gpu_resource.GPUSpecificationRepository;
import gpu_seff.GpuWorkloadActionRepository;

@OnEvent(when = ArchitectureModelsTabBuilderStarted.class)
@OnEvent(when = WorkflowLaunchConfigurationBuilderInitialized.class)
public class ModelTabConfigurer implements SystemBehaviorExtension {

	
	@Subscribe
	public void onArchitectureModelsTab(final ArchitectureModelsTabBuilderStarted event) {
		event.newModelDefinition()
			 .fileName("aiModel")
			 .fileExtensions(new String[] { "*.ai" })
			 .modelClass(AIModel.class)
			 .label("AI Model")
			 .build();
		
		event.newModelDefinition()
			 .fileName("gpuSpecificationRepository")
			 .fileExtensions(new String[] { "*.gpu_resource" })
			 .modelClass(GPUSpecificationRepository.class)
			 .label("GPU Specification Repository Model")
			 .build();
		
		event.newModelDefinition()
			 .fileName("gpuWorkloadActionRepository")
			 .fileExtensions(new String[] { "*.gpu_seff" })
			 .modelClass(GpuWorkloadActionRepository.class)
			 .label("GPU Workload Action Repository Model")
			 .build();
	}
	
	@Subscribe
	public void onWorkflowConfigurationInitialized(final WorkflowLaunchConfigurationBuilderInitialized event) {
		event.getConfiguration("aiModel", 
				"", 
				(conf, modelFile) -> conf.addOtherModelFile((String) modelFile));
		
		event.getConfiguration("gpuSpecificationRepository", 
				"", 
				(conf, modelFile) -> conf.addOtherModelFile((String) modelFile));
		
		event.getConfiguration("gpuWorkloadActionRepository", 
				"", 
				(conf, modelFile) -> conf.addOtherModelFile((String) modelFile));
	}
}
