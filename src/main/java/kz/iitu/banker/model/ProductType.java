package kz.iitu.banker.model;

/** Тип продукта, который просит клиент. */
public enum ProductType {
    CREDIT("Кредит", 0.18, 60),
    INSTALLMENT("Рассрочка", 0.0, 12);

    private final String label;
    private final double annualRate;
    private final int maxTerm;

    ProductType(String label, double annualRate, int maxTerm) {
        this.label = label;
        this.annualRate = annualRate;
        this.maxTerm = maxTerm;
    }

    public String label() { return label; }
    public int maxTerm() { return maxTerm; }

    /** Во сколько раз итоговая сумма больше суммы заявки (простая годовая ставка). */
    public double factor(int termMonths) {
        return 1.0 + annualRate * termMonths / 12.0;
    }

    /** Ежемесячный платёж, округлённый до 100 тенге. */
    public long payment(long amount, int termMonths) {
        if (amount <= 0 || termMonths <= 0) return 0;
        double total = amount * factor(termMonths);
        return Math.round(total / termMonths / 100.0) * 100;
    }
}
