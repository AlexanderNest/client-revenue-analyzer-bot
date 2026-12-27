package ru.nesterov.bot.handlers.implementation.invocable.stateful.createClient;

public enum State {
    STARTED,
    NAME_INPUT,
    PRICE_INPUT,
    DESCRIPTION_INPUT,
    NUMBER_INPUT,
    ACQUISITION_SOURCE_INPUT,
    CLIENT_NAME_GENERATION_INPUT,
    FINISH
}
