package dev.ctrlneo.ctrlmotion.api;

public final class ImpulseCheck {
    public static void run() {
        for (double rise : new double[]{.3, 1.1, 3}) {
            if (ImpulseTrack.cameraCurve(0, rise) != 0 || ImpulseTrack.cameraCurve(rise, rise) != 1
                    || ImpulseTrack.cameraCurve(rise + 12, rise) != 0) throw new AssertionError("Kick endpoints");
            double last = 0;
            for (int i = 1; i <= 300; i++) {
                double t = i / 20.;
                double value = ImpulseTrack.cameraCurve(t, rise);
                if (value < 0 || value > 1 || (t <= rise && value < last) || (t > rise && value > last))
                    throw new AssertionError("Camera reversal at " + t);
                last = value;
            }
        }
        if (ImpulseTrack.itemCurve(0, 1, 5) != 0 || ImpulseTrack.itemCurve(1, 1, 5) != 1
                || ImpulseTrack.itemCurve(4, 1, 5) >= 0 || ImpulseTrack.itemCurve(6, 1, 5) != 0)
            throw new AssertionError("Item kick and settle");
        var track = new ImpulseTrack();
        track.add(0, 1, 2, 1);
        var initial = track.sample(1, 1);
        track.releaseItem();
        var hidden = track.sample(1, 1);
        if (hidden.cameraPitch() != -2 || hidden.itemPitch() != 0) throw new AssertionError("Slot change");
        track.add(0, 1, 2, 1);
        var next = track.sample(1, 1);
        if (next.cameraYaw() != 2 || next.itemPitch() != initial.itemPitch())
            throw new AssertionError("Overlapping impulses");
        track.sample(13, 1);
        if (!track.isEmpty()) throw new AssertionError("Expired impulses");
        track.add(14, new ImpulseTrack.Timing(1, 2, 2, 6), 1, 0);
        if (track.sample(15, 1).cameraPitch() != -1 || track.sample(16, 1).itemPitch() != 1)
            throw new AssertionError("Independent peaks");
        var tail = track.sample(17, 1);
        if (tail.itemPitch() <= 0 || tail.cameraPitch() != 0) throw new AssertionError("Item tail cut short");
        track.sample(22, 1);
        if (!track.isEmpty()) throw new AssertionError("Item tail did not expire");
    }
}
