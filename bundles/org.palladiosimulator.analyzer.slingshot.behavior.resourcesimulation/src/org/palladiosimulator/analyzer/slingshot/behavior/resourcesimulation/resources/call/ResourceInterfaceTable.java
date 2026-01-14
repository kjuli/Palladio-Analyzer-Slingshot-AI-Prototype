package org.palladiosimulator.analyzer.slingshot.behavior.resourcesimulation.resources.call;

import java.util.HashMap;
import java.util.Map;

import org.palladiosimulator.pcm.resourcetype.ResourceInterface;
import org.palladiosimulator.pcm.resourcetype.ResourceSignature;

public class ResourceInterfaceTable {

	private final Map<ResourceCallId, ResourceCallAction> resourceCallDelegation = new HashMap<>();
	
	
	
	public record ResourceCallId(
			ResourceInterface resourceInterface,
			ResourceSignature resourceSignature) {
	}
}
