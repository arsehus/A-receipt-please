package kz.iitu.banker.logic;

import kz.iitu.banker.db.Loan;
import kz.iitu.banker.model.ChatMessage;
import kz.iitu.banker.model.Client;
import kz.iitu.banker.model.PersonName;
import kz.iitu.banker.model.Sender;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Состояние в пределах смены. Архив решений хранится отдельно в таблицах SQLite. */
public record GameState(int version, DaySummary today, DaySummary totals, int minute, long totalTick,
                        int seq, int shownMinute, Client client, boolean waiting,
                        List<Loan> pendingLoans, List<PersonName> stopPersons,
                        List<ChatMessage> messages, Map<Sender, Integer> unread,
                        int chatIn, Sender nextSpeaker, Set<Integer> reported, TutorialProgress tutorial) {
    public record TutorialProgress(int step, int decisions, String first, String second) {}

    public GameState {
        if (version != 1 || today.day() < 1 || today.day() > GameConfig.TOTAL_DAYS
                || totals.day() != today.day() || minute < 0 || minute >= GameConfig.WORK_DAY_MINUTES
                || client.getId() <= 0 || client.getTruth() == null || client.getProduct() == null
                || client.getIdExpiry() == null || client.getStatement().isEmpty()
                || nextSpeaker == null || seq != today.served() + (waiting ? 0 : 1)) {
            throw new IllegalArgumentException("Повреждённое или несовместимое сохранение");
        }
        pendingLoans = List.copyOf(pendingLoans);
        stopPersons = List.copyOf(stopPersons);
        messages = List.copyOf(messages);
        unread = Map.copyOf(unread);
        reported = Set.copyOf(reported);
    }
}
