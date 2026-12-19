package kz.iitu.banker.logic;

import kz.iitu.banker.model.Client;

/** Сообщение интерфейсу: игрок принял решение по заявке (нужно для анимации штампа). Каждый раз новый объект. */
public record DecisionEvent(Client client, boolean approved) {}
