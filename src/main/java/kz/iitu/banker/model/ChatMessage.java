package kz.iitu.banker.model;

public record ChatMessage(Sender sender, String text, String time, int day, int delta) {}
