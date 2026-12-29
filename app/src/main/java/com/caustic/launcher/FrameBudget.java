package com.caustic.launcher;

/** Count rendered frames, never the idle time between them. Recover more slowly than we downshift. */
final class FrameBudget {
    private int samples, late, healthy;
    private boolean reduced;

    boolean sample(long duration,long deadline) {
        if(duration<=0) return reduced;
        long budget = deadline>0 ? deadline : 16_666_667L;
        if(duration>budget+budget/3) late++;
        if(++samples==36) {
            if(late>=12) { reduced=true; healthy=0; }
            else if(reduced && late<=2) {
                if(++healthy>=5) { reduced=false; healthy=0; }
            } else healthy=0;
            samples=late=0;
        }
        return reduced;
    }
}
