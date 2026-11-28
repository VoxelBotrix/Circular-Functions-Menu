package dev.voxelbotrix.cfm.action;

import dev.voxelbotrix.cfm.logging.CfmLog;

public final class ActionDispatcher {
    public void execute(ActionExecutable entry, String traceId) {
        dispatch(entry, traceId);
    }

    public ActionDispatchResult dispatch(ActionExecutable entry, String traceId) {
        CfmLog.LOGGER.info(
            "event=action.execute.started trace_id={} module=action class=ActionDispatcher method=dispatch action_type={} outcome=started",
            traceId,
            entry.actionType()
        );
        try {
            ActionOutcome outcome = entry.action().execute(traceId);
            if (outcome == ActionOutcome.SUCCESS) {
                CfmLog.LOGGER.info(
                    "event=action.execute.completed trace_id={} module=action class=ActionDispatcher method=dispatch action_type={} outcome=success",
                    traceId,
                    entry.actionType()
                );
                return new ActionDispatchResult(ActionOutcome.SUCCESS, "", traceId);
            }
            if (outcome == ActionOutcome.UNAVAILABLE) {
                CfmLog.LOGGER.debug(
                    "event=action.execute.completed trace_id={} module=action class=ActionDispatcher method=dispatch action_type={} outcome=unavailable error_code=CFM_ACTION_UNAVAILABLE",
                    traceId,
                    entry.actionType()
                );
                return new ActionDispatchResult(ActionOutcome.UNAVAILABLE, "CFM_ACTION_UNAVAILABLE", traceId);
            }
            CfmLog.LOGGER.error(
                "event=action.execute.failed trace_id={} module=action class=ActionDispatcher method=dispatch action_type={} outcome=failure error_code=CFM_ACTION_REPORTED_FAILURE",
                traceId,
                entry.actionType()
            );
            return new ActionDispatchResult(ActionOutcome.FAILURE, "CFM_ACTION_REPORTED_FAILURE", traceId);
        } catch (RuntimeException exception) {
            CfmLog.LOGGER.error(
                "event=action.execute.failed trace_id={} module=action class=ActionDispatcher method=dispatch action_type={} error_code=CFM_ACTION_EXECUTION_FAILED outcome=failure",
                traceId,
                entry.actionType(),
                exception
            );
            return new ActionDispatchResult(ActionOutcome.FAILURE, "CFM_ACTION_EXECUTION_FAILED", traceId);
        }
    }
}
