package dev.astatin.knife;

/** The knife shapes the client can hold in first person. */
public enum KnifeModel {
    KARAMBIT("Karambit", "Curved talon blade, finger ring handle."),
    BUTTERFLY("Butterfly", "Twin handles with a long green blade.");

    public final String label;
    public final String description;

    KnifeModel(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public static String[] labels() {
        KnifeModel[] values = values();
        String[] result = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = values[i].label;
        }
        return result;
    }

    public static KnifeModel byIndex(int index) {
        KnifeModel[] values = values();
        if (index < 0 || index >= values.length) {
            return KARAMBIT;
        }
        return values[index];
    }
}
