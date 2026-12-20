package kz.iitu.banker.db;

import java.util.ArrayList;
import java.util.List;

public record Portfolio(List<Day> days, List<Integer> counts) {
    public record Day(int number, double risk, int approvals) {}
    public int total() { return counts.stream().mapToInt(Integer::intValue).sum(); }

    /** Десятые доли процента распределяем по наибольшим остаткам. */
    public double percent(int sector) {
        int n = total();
        if (n == 0) return 0;
        int[] units = new int[4], tails = new int[4];
        int left = 1000;
        for (int i = 0; i < 4; i++) {
            int ratio = counts.get(i) * 1000;
            units[i] = ratio / n;
            tails[i] = ratio % n;
            left -= units[i];
        }
        while (left-- > 0) {
            int max = 0;
            for (int i = 1; i < 4; i++) if (tails[i] > tails[max]) max = i;
            units[max]++;
            tails[max] = -1;
        }
        return units[sector] / 10.0;
    }

    public static Portfolio read(Database db, int today, boolean week) {
        return db.transaction(conn -> {
            List<Day> days = new ArrayList<>();
            int[] counts = new int[4];
            String sql = """
                    SELECT day, player_decision, correct_decision, COUNT(*) AS n,
                           SUM(risk_score) AS risk, COUNT(risk_score) AS samples
                    FROM application WHERE status='DECIDED' AND day<=?
                    GROUP BY day, player_decision, correct_decision ORDER BY day
                    """;
            double[] scores = new double[today+1];
            int[] samples = new int[today+1];
            try (var ps = conn.prepareStatement(sql)) {
                ps.setInt(1, today);
                try (var rows = ps.executeQuery()) {
                    while (rows.next()) {
                        int d = rows.getInt("day");
                        boolean approved = "APPROVE".equals(rows.getString("player_decision"));
                        boolean reliable = "APPROVE".equals(rows.getString("correct_decision"));
                        if (approved) {
                            scores[d] += rows.getDouble("risk");
                            samples[d] += rows.getInt("samples");
                        }
                        if (d >= today - (week ? 6 : 0))
                            counts[approved ? (reliable ? 0 : 2) : (reliable ? 3 : 1)] += rows.getInt("n");
                    }
                }
            }
            for (int d = 1; d <= today; d++)
                if (samples[d] != 0) days.add(new Day(d, scores[d] / samples[d], samples[d]));
            return new Portfolio(List.copyOf(days), List.of(counts[0], counts[1], counts[2], counts[3]));
        });
    }
}
