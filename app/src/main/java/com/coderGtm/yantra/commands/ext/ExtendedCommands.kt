package com.coderGtm.yantra.commands.ext

import com.coderGtm.yantra.commands.CommandDispatcher
import com.coderGtm.yantra.commands.CommandHandler

object ExtendedCommands {
    fun buildAll(
        dispatcherProvider: () -> CommandDispatcher,
        contactsRepository: ContactsRepository,
        dictionaryService: DictionaryService,
        translateService: TranslateService,
        quoteService: QuoteService,
        boredService: BoredService,
    ): List<CommandHandler> = listOf(
        // Customization
        AliasCommand(dispatcherProvider),
        UnaliasCommand(),
        ThemeCommand(),
        SetClrCommand(),
        BgCommand(),
        // Comms & Device
        CallCommand(contactsRepository),
        TextCommand(contactsRepository),
        EmailCommand(),
        NotifyCommand(),
        ScreenTimeCommand(),
        BatteryCommand(),
        AlarmCommand(),
        BluetoothCommand(),
        InternetCommand(),
        SpeedtestCommand(),
        TtsCommand(),
        MusicCommand(),
        InfoCommand(),
        UninstallCommand(),
        // Web & Knowledge
        SearchCommand(),
        WebCommand(),
        NewsCommand(),
        TimeCommand(),
        DictCommand(dictionaryService),
        TranslateCommand(translateService),
        NotesCommand(),
        QuoteCommand(quoteService),
        BoredCommand(boredService),
    )
}
