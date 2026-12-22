package com.example.gifserverv2.domain.score.service;

public record VoteTally(int totalScore, int firstCount, int secondCount, int thirdCount) {

    public static final int FIRST_POINTS = 5;
    public static final int SECOND_POINTS = 3;
    public static final int THIRD_POINTS = 1;

    private static final VoteTally EMPTY = new VoteTally(0, 0, 0, 0);

    public static VoteTally empty() {
        return EMPTY;
    }

    public static VoteTally ofCounts(int first, int second, int third) {
        return new VoteTally(first * FIRST_POINTS + second * SECOND_POINTS + third * THIRD_POINTS, first, second, third);
    }

    public VoteTally plus(int voteRank) {
        return switch (voteRank) {
            case 1 -> new VoteTally(totalScore + FIRST_POINTS, firstCount + 1, secondCount, thirdCount);
            case 2 -> new VoteTally(totalScore + SECOND_POINTS, firstCount, secondCount + 1, thirdCount);
            case 3 -> new VoteTally(totalScore + THIRD_POINTS, firstCount, secondCount, thirdCount + 1);
            default -> throw new IllegalArgumentException("Unsupported vote rank: " + voteRank);
        };
    }

    public int voteCount() {
        return firstCount + secondCount + thirdCount;
    }
}
