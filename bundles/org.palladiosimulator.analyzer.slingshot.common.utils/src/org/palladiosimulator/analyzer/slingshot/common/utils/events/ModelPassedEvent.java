package org.palladiosimulator.analyzer.slingshot.common.utils.events;

import org.eclipse.emf.ecore.EObject;
import org.palladiosimulator.analyzer.slingshot.common.events.AbstractGenericEvent;

public class ModelPassedEvent<M extends EObject> extends AbstractGenericEvent<M, M> {
	
	
	public ModelPassedEvent(final M modelElement) {
		this(modelElement, 0.0);
	}
	
	@SuppressWarnings("unchecked")
	public ModelPassedEvent(final M modelElement, final double delay) {
		super((Class<M>) modelElement.getClass(), modelElement, delay);
	}
	
	public M getModelElement() {
		return this.getEntity();
	}
}
