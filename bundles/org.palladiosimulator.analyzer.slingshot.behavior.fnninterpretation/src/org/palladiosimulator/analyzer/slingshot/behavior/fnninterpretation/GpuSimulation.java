package org.palladiosimulator.analyzer.slingshot.behavior.fnninterpretation;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import javax.inject.Inject;

import org.eclipse.emf.ecore.EObject;
import org.palladiosimulator.analyzer.slingshot.behavior.systemsimulation.entities.resource.ResourceDemandRequest;
import org.palladiosimulator.analyzer.slingshot.behavior.systemsimulation.entities.resource.ResourceDemandRequest.ResourceType;
import org.palladiosimulator.analyzer.slingshot.behavior.systemsimulation.entities.seff.SEFFInterpretationContext;
import org.palladiosimulator.analyzer.slingshot.behavior.systemsimulation.events.ResourceDemandRequested;
import org.palladiosimulator.analyzer.slingshot.behavior.systemsimulation.events.SEFFModelPassedElement;
import org.palladiosimulator.analyzer.slingshot.core.extension.SimulationBehaviorExtension;
import org.palladiosimulator.analyzer.slingshot.eventdriver.annotations.Subscribe;
import org.palladiosimulator.analyzer.slingshot.eventdriver.annotations.eventcontract.OnEvent;
import org.palladiosimulator.analyzer.slingshot.eventdriver.returntypes.Result;
import org.palladiosimulator.pcm.allocation.Allocation;
import org.palladiosimulator.pcm.allocation.AllocationContext;
import org.palladiosimulator.pcm.core.PCMRandomVariable;
import org.palladiosimulator.pcm.resourceenvironment.ProcessingResourceSpecification;
import org.palladiosimulator.pcm.resourcetype.ProcessingResourceType;
import org.palladiosimulator.pcm.seff.AbstractAction;
import org.palladiosimulator.pcm.seff.InternalAction;
import org.palladiosimulator.pcm.seff.seff_performance.ParametricResourceDemand;
import org.palladiosimulator.pcm.seff.seff_performance.SeffPerformanceFactory;

import ai.fnn.FNNLayer;
import ai.fnn.FNNModel;
import de.uka.ipd.sdq.simucomframework.variables.StackContext;
import gpu_resource.GPUSpecification;
import gpu_resource.GPUSpecificationRepository;
import gpu_seff.GPUWorkloadAction;
import gpu_seff.GpuWorkloadActionRepository;
import gpu_seff.InferenceAction;

@OnEvent(when = SEFFModelPassedElement.class, then = { SEFFModelPassedElement.class, ResourceDemandRequested.class })
public class GpuSimulation implements SimulationBehaviorExtension {

    /**
     * State machine phases of a GPU job represented by a {@link GPUWorkloadAction}.
     *
     * <p>Interpretation flow (conceptually):</p>
     * <ol>
     *   <li>PRE_CPU: issue CPU resource demand for pre-processing</li>
     *   <li>H2D: delay for host-to-device transfer</li>
     *   <li>GPU: delay for GPU execution (max of compute vs memory bound estimate)</li>
     *   <li>D2H: delay for device-to-host transfer</li>
     *   <li>POST_CPU: issue CPU resource demand for post-processing</li>
     * </ol>
     *
     * <p>This implementation re-enters the same {@link InternalAction} by temporarily setting its successor to itself.</p>
     */
    public enum GPUJobType {
        PRE_CPU,
        H2D,
        GPU,
        D2H,
        POST_CPU
    }

    private static final String CPU = "CPU";
    private static final String GPU = "GPU";
    private static final String MEMORY = "Memory";

    private final Map<GPUWorkloadAction, JobState> jobStates = new HashMap<>();

    private final Allocation allocation;
    private final GPUSpecificationRepository gpuSpecificationRepository;
    private final GpuWorkloadActionRepository workloadRepository;

    @Inject
    public GpuSimulation(
            final Allocation allocation,
            final GPUSpecificationRepository gpuSpecificationRepository,
            final GpuWorkloadActionRepository workloadRepository
    ) {
        this.allocation = allocation;
        this.gpuSpecificationRepository = gpuSpecificationRepository;
        this.workloadRepository = workloadRepository;
    }

    /**
     * Entry point for SEFF traversal events.
     *
     * This extension only reacts to {@link InternalAction}s that are referenced by a {@link GPUWorkloadAction}
     * in {@link GpuWorkloadActionRepository}. If no such mapping exists, this is not a GPU workload step.
     */
    @Subscribe
    public Result<?> onSEFFModel(final SEFFModelPassedElement<EObject> event) {
        final EObject entity = event.getEntity();
        if (!(entity instanceof InternalAction internalAction)) {
            return Result.empty();
        }

        final Optional<GPUWorkloadAction> gpuWorkloadAction = findWorkloadAction(internalAction);
        if (gpuWorkloadAction.isEmpty()) {
            return Result.empty();
        }

        final GPUWorkloadAction action = gpuWorkloadAction.get();
        final JobState state = jobStates.computeIfAbsent(action, a -> initializeJob(a, event.getContext()));

        return handlePhase(action, state, event);
    }

    /**
     * Resolves the {@link GPUWorkloadAction} that references the given {@link InternalAction}.
     */
    private Optional<GPUWorkloadAction> findWorkloadAction(final InternalAction internalAction) {
        return workloadRepository.getGpuWorkloadActions()
                .stream()
                .filter(gpuAction -> gpuAction.getInternalAction().getId().equals(internalAction.getId()))
                .findFirst();
    }

    /**
     * Creates and registers a fresh {@link JobState} and prepares re-entry for the job's internal action.
     */
    private JobState initializeJob(final GPUWorkloadAction action, final SEFFInterpretationContext context) {
        final AbstractAction originalSuccessor = action.getInternalAction().getSuccessor_AbstractAction();
        final JobState state = new JobState(originalSuccessor, context, allocation);

        state.jobType = GPUJobType.PRE_CPU;
        forceReentry(action);

        return state;
    }

    /**
     * Ensures the internal action will be re-entered after a demand/delay by pointing its successor to itself.
     */
    private void forceReentry(final GPUWorkloadAction action) {
        action.getInternalAction().setSuccessor_AbstractAction(action.getInternalAction());
    }

    /**
     * Restores the original successor so SEFF traversal continues after the job is done.
     */
    private void restoreOriginalSuccessor(final GPUWorkloadAction action, final JobState state) {
        action.getInternalAction().setSuccessor_AbstractAction(state.actualSuccessor);
    }

    private Result<?> handlePhase(
            final GPUWorkloadAction action,
            final JobState state,
            final SEFFModelPassedElement<EObject> event
    ) {
        return switch (state.jobType) {
            case PRE_CPU -> handlePreCpu(action, state, event);
            case H2D -> handleH2D(action, state, event);
            case GPU -> handleGpuPhase(action, state, event);
            case D2H -> handleD2H(action, state, event);
            case POST_CPU -> handlePostCpu(action, state, event);
        };
    }

    /**
     * PRE_CPU: issue CPU resource demand for pre-processing.
     */
    private Result<?> handlePreCpu(
            final GPUWorkloadAction action,
            final JobState state,
            final SEFFModelPassedElement<EObject> event
    ) {
        state.jobType = GPUJobType.H2D;
        return Result.of(createResourceDemandRequest(action, state.cpuProcessingType, action.getPreProcess(), event.getContext()));
    }

    /**
     * H2D: delay based on "byteTransfered" expression (preserves original semantics),
     * then transition to GPU phase.
     */
    private Result<?> handleH2D(
            final GPUWorkloadAction action,
            final JobState state,
            final SEFFModelPassedElement<EObject> event
    ) {
        final double delay = evaluateDouble(action.getByteTransfered().getSpecification(), event);
        state.jobType = GPUJobType.GPU;
        return Result.of(delayedReentry(action, event, delay));
    }

    /**
     * GPU: approximate GPU execution duration by delaying for max(computeBound, memoryBound).
     */
    private Result<?> handleGpuPhase(
            final GPUWorkloadAction action,
            final JobState state,
            final SEFFModelPassedElement<EObject> event
    ) {
        final ProcessingResourceSpecification gpuSpec = getProcessingSpec(GPU, event.getContext());
        final ProcessingResourceSpecification memSpec = getProcessingSpec(MEMORY, event.getContext());

        final long computeFactor = getGpuSpec(gpuSpec)
                .map(spec -> spec.getNumberCorePerSm() * spec.getNumberSm())
                .orElse(1L);

        final double gpuRate = evaluateDouble(gpuSpec.getProcessingRate_ProcessingResourceSpecification().getSpecification(), event);
        final double memRate = evaluateDouble(memSpec.getProcessingRate_ProcessingResourceSpecification().getSpecification(), event);
        
        final double computeDemand;
        final double memoryDemand;
        if (action instanceof final InferenceAction inferenceAction) {
        	// Get demand from AI model instead.
        	if (inferenceAction.getAiModel() instanceof final FNNModel fnnModel) {
        		final int batchSize = 1; // TODO
        		int memoryResult = 0;
        		int computeResult = 0;
        		
        		for (int i = 0; i < fnnModel.getFnnlayer().size() - 1; i++) {
        			final FNNLayer currentLayer = fnnModel.getFnnlayer().get(i);
        			final FNNLayer nextLayer = fnnModel.getFnnlayer().get(i + 1);
        			memoryResult += batchSize * currentLayer.getSize() + batchSize * nextLayer.getSize() + currentLayer.getSize() * nextLayer.getSize() + nextLayer.getSize();
        			computeResult += batchSize * currentLayer.getSize() * nextLayer.getSize();
        		}
        		
        		computeDemand = computeResult;
        		memoryDemand = memoryResult * fnnModel.getPrecision().getValue();
        	}
        	
        	throw new IllegalStateException("Only FNNModels currently supported");
        } else {
        	computeDemand = evaluateDouble(action.getCompute().getSpecification(), event);
        	memoryDemand = evaluateDouble(action.getMemory().getSpecification(), event);
        }

        final double computeBound = computeDemand  / (computeFactor * gpuRate);
        final double memoryBound = memoryDemand / memRate;

        final double maxDemand = Math.max(computeBound, memoryBound);

        state.jobType = GPUJobType.D2H;
        return Result.of(delayedReentry(action, event, maxDemand));
    }

    /**
     * D2H: delay based on "byteTransfered" expression (preserves original semantics),
     * then transition to POST_CPU.
     */
    private Result<?> handleD2H(
            final GPUWorkloadAction action,
            final JobState state,
            final SEFFModelPassedElement<EObject> event
    ) {
        final double delay = evaluateDouble(action.getByteTransfered().getSpecification(), event);
        state.jobType = GPUJobType.POST_CPU;
        return Result.of(delayedReentry(action, event, delay));
    }

    /**
     * POST_CPU: restore successor and issue CPU resource demand for post-processing.
     */
    private Result<?> handlePostCpu(
            final GPUWorkloadAction action,
            final JobState state,
            final SEFFModelPassedElement<EObject> event
    ) {
        restoreOriginalSuccessor(action, state);
        return Result.of(createResourceDemandRequest(action, state.cpuProcessingType, action.getPostProcess(), event.getContext()));
    }

    /**
     * Helper to build a delayed {@link SEFFModelPassedElement} that re-enters the same GPU workload action.
     */
    private SEFFModelPassedElement<EObject> delayedReentry(
            final GPUWorkloadAction action,
            final SEFFModelPassedElement<EObject> event,
            final double delay
    ) {
        return new SEFFModelPassedElement<>(action, event.getContext(), delay);
    }

    /**
     * Evaluates a PCM random-variable specification into a {@code double} using the current user stack frame.
     */
    private double evaluateDouble(final String specification, final SEFFModelPassedElement<EObject> event) {
        return StackContext.evaluateStatic(
                specification,
                Double.class,
                event.getContext().getRequestProcessingContext().getUser().getStack().currentStackFrame()
        );
    }

    private Optional<GPUSpecification> getGpuSpec(final ProcessingResourceSpecification gpuSpecOrig) {
        return gpuSpecificationRepository.getSpecifications()
                .stream()
                .filter(spec -> spec.getProcessingResourceSpecification().getId().equals(gpuSpecOrig.getId()))
                .findFirst();
    }

    /**
     * Creates a {@link ResourceDemandRequested} event for an active resource demand bound to the given internal action.
     */
    private ResourceDemandRequested createResourceDemandRequest(
            final GPUWorkloadAction gpuWorkloadAction,
            final ProcessingResourceType processingResourceType,
            final PCMRandomVariable spec,
            final SEFFInterpretationContext context
    ) {
        final ParametricResourceDemand demand = SeffPerformanceFactory.eINSTANCE.createParametricResourceDemand();
        demand.setAction_ParametricResourceDemand(gpuWorkloadAction.getInternalAction());
        demand.setRequiredResource_ParametricResourceDemand(processingResourceType);
        demand.setSpecification_ParametericResourceDemand(spec);

        final ResourceDemandRequest request = ResourceDemandRequest.builder()
                .withAssemblyContext(context.getAssemblyContext())
                .withSeffInterpretationContext(context)
                .withResourceType(ResourceType.ACTIVE)
                .withParametricResourceDemand(demand)
                .build();

        return new ResourceDemandRequested(request);
    }

    /**
     * Resolves the processing resource specification by name (e.g., CPU/GPU/Memory) from the allocated resource container
     * of the current assembly context.
     */
    private ProcessingResourceSpecification getProcessingSpec(final String name, final SEFFInterpretationContext context) {
        final AllocationContext allocContext = findAllocationContext(context);

        return allocContext.getResourceContainer_AllocationContext()
                .getActiveResourceSpecifications_ResourceContainer()
                .stream()
                .filter(spec -> spec.getActiveResourceType_ActiveResourceSpecification().getEntityName().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Specification for " + name + " not present."));
    }

    private AllocationContext findAllocationContext(final SEFFInterpretationContext context) {
        return allocation.getAllocationContexts_Allocation()
                .stream()
                .filter(c -> c.getAssemblyContext_AllocationContext().getId().equals(context.getAssemblyContext().getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("AllocationContext not found for assembly context."));
    }

    /**
     * Per-workload state used by the GPU job interpretation state machine.
     */
    public static final class JobState {

        private final ProcessingResourceType cpuProcessingType;
        private final ProcessingResourceType memoryProcessingType;
        private final ProcessingResourceType gpuProcessingType;

        /**
         * The successor that was originally configured on the internal action before we forced re-entry.
         */
        private final AbstractAction actualSuccessor;

        private GPUJobType jobType;

        JobState(final AbstractAction actualSuccessor, final SEFFInterpretationContext context, final Allocation allocation) {
            this.actualSuccessor = actualSuccessor;

            // These are currently not all used in the logic, but keeping them matches the original design intent.
            this.cpuProcessingType = getProcessingType(CPU, context, allocation);
            this.memoryProcessingType = getProcessingType(MEMORY, context, allocation);
            this.gpuProcessingType = getProcessingType(GPU, context, allocation);
        }

        private static ProcessingResourceType getProcessingType(
                final String name,
                final SEFFInterpretationContext context,
                final Allocation allocation
        ) {
            final AllocationContext allocContext = allocation.getAllocationContexts_Allocation()
                    .stream()
                    .filter(c -> c.getAssemblyContext_AllocationContext().getId().equals(context.getAssemblyContext().getId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("AllocationContext not found for assembly context."));

            return allocContext.getResourceContainer_AllocationContext()
                    .getActiveResourceSpecifications_ResourceContainer()
                    .stream()
                    .map(spec -> spec.getActiveResourceType_ActiveResourceSpecification())
                    .filter(type -> type.getEntityName().equals(name))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("ResourceType " + name + " not present."));
        }
    }
}
