package com.example.gifserverv2.domain.score.service;

public record RankedEntry<T>(T item, VoteTally tally, int rank, boolean tied) {
}
