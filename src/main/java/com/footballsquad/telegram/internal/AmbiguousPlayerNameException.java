package com.footballsquad.telegram.internal;

public class AmbiguousPlayerNameException extends RuntimeException {

    private final String firstName;
    private final String lastName;
    private final int count;

    public AmbiguousPlayerNameException(String firstName, String lastName, int count) {
        super("Multiple players found for name: " + firstName + " " + lastName + " (" + count + ")");
        this.firstName = firstName;
        this.lastName = lastName;
        this.count = count;
    }

    public String firstName() {
        return firstName;
    }

    public String lastName() {
        return lastName;
    }

    public int count() {
        return count;
    }
}
