package org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation.ui;

import java.util.List;

import javax.inject.Inject;

import org.apache.log4j.Logger;
import org.eclipse.emf.ecore.EObject;
import org.palladiosimulator.analyzer.slingshot.core.extension.ModelProvider;
import org.palladiosimulator.analyzer.slingshot.core.extension.PCMResourceSetPartitionProvider;

import ai.AIModel;
import ai.AIPackage;

public class FNNModelProvider implements ModelProvider<AIModel> {

	private static final Logger LOGGER = Logger.getLogger(FNNModelProvider.class);

	private final PCMResourceSetPartitionProvider provider;
	
	@Inject
	public FNNModelProvider(final PCMResourceSetPartitionProvider provider) {
		this.provider = provider;
	}
	
	@Override
	public AIModel get() {
		final List<EObject> models = provider.get().getElement(AIPackage.eINSTANCE.getAIModel());
		if (models.size() == 0) {
			LOGGER.warn("No AI model provided.");
			return null;
		}
		
		return (AIModel) models.get(0);
	}

}
