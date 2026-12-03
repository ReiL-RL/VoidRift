package me.reil.voidrift.objective;

import java.util.Collections;
import java.util.List;

/**
 * A single stage in a quest chain.
 * Contains a list of objectives that must be completed to advance to the next stage.
 */
public final class QuestStage {

    private final List<Objective> objectives;
    private final String message;
    private final boolean completeOnAll;

    public QuestStage(List<Objective> objectives, String message) {
        this(objectives, message, true);
    }

    public QuestStage(List<Objective> objectives, String message, boolean completeOnAll) {
        this.objectives = objectives != null ? objectives : Collections.<Objective>emptyList();
        this.message = message;
        this.completeOnAll = completeOnAll;
    }

    public List<Objective> getObjectives() { return objectives; }
    public String getMessage() { return message; }
    public boolean isCompleteOnAll() { return completeOnAll; }
}
