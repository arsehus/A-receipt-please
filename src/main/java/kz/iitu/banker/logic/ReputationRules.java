package kz.iitu.banker.logic;

/**
 * Единственное место, где записаны изменения репутации (см. docs/STAGE3_DESIGN.md, раздел 2.5).
 * Репутацию меняют только качество решений и результаты возврата; скорость и количество заявок не влияют.
 */
public final class ReputationRules {
    private ReputationRules() {}

    public static final int REPAID = 2;
    public static final int REPAID_VIP = 5;
    public static final int DEFAULT = -6;
    public static final int BAD_APPROVAL = -2;
    public static final int COMPLAINT = -2;
}
