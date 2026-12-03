package me.reil.voidrift.wizard;

import me.reil.voidrift.portal.PortalType;

import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;

public final class WizardSession {

    private final String eventId;
    private WizardStep step;
    private final List<WizardStep> history = new ArrayList<>();
    private PortalType entryType;
    private final Location startLocation;
    private Location entryLocation;
    private int dynamicCount;
    private int intermediateCount;

    /** Stores pairs: [locA, locB, locA, locB, ...] for intermediate portals */
    private final List<Location> intermediatePairs;

    public WizardSession(String eventId, WizardStep step, Location startLocation) {
        this.eventId = eventId;
        this.step = step;
        this.entryType = PortalType.ENTRY;
        this.startLocation = startLocation != null ? startLocation.clone() : null;
        this.entryLocation = null;
        this.dynamicCount = 0;
        this.intermediateCount = 0;
        this.intermediatePairs = new ArrayList<Location>();
    }

    public String getEventId() {
        return eventId;
    }

    public WizardStep getStep() {
        return step;
    }

    public void setStep(WizardStep newStep) {
        if (newStep == this.step) return;
        history.add(this.step);
        this.step = newStep;
    }

    public WizardStep getPreviousStep() {
        return history.isEmpty() ? null : history.get(history.size() - 1);
    }

    public PortalType getEntryType() {
        return entryType;
    }

    public void setEntryType(PortalType entryType) {
        this.entryType = entryType;
    }

    public Location getStartLocation() {
        return startLocation != null ? startLocation.clone() : null;
    }

    public Location getEntryLocation() {
        return entryLocation != null ? entryLocation.clone() : null;
    }

    public void setEntryLocation(Location entryLocation) {
        this.entryLocation = entryLocation != null ? entryLocation.clone() : null;
    }

    public int getDynamicCount() {
        return dynamicCount;
    }

    public void incrementDynamicCount() {
        this.dynamicCount++;
    }

    public int getIntermediateCount() {
        return intermediateCount;
    }

    public void incrementIntermediateCount() {
        this.intermediateCount++;
    }

    public List<Location> getIntermediatePairs() {
        return intermediatePairs;
    }

    /** Go back to the previous step. Returns true if back was possible. */
    public boolean goBack() {
        if (history.isEmpty() || getPreviousStep() == WizardStep.CHOOSE_TYPE) return false;
        this.step = history.remove(history.size() - 1);
        return true;
    }
}
