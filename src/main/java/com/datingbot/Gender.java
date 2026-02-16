package com.datingbot;

public enum Gender {
    MALE("Мужской"),
    FEMALE("Женский"),
    OTHER("Другой"),
    ANY("Любой");

    private final String displayName;

    Gender(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static Gender fromString(String text) {
        for (Gender gender : Gender.values()) {
            if (gender.name().equalsIgnoreCase(text)) {
                return gender;
            }
        }
        return OTHER;
    }
}