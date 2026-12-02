package com.rentaltracker.transport.screens;

import com.rentaltracker.domain.ItemDomain;
import com.rentaltracker.service.ItemService;
import com.rentaltracker.service.Session;
import com.rentaltracker.transport.Prompter;

/**
 * Three prompts, then the item is listed as available.
 *
 * The screen does not check the fields itself: it hands the raw input to ItemService,
 * which runs ItemValidator. A bad field (blank name, negative cost...) comes back as a
 * ValidationException that goes up to MainMenu, which shows the message and returns to the menu.
 * The only check done here is turning the cost text into a number (askInt), because that is
 * parsing, not a business rule.
 */

public class ListItemScreen {

    private final Prompter prompter;
    private final ItemService items;

    public ListItemScreen(Prompter prompter, ItemService items) {
        this.prompter = prompter;
        this.items = items;
    }

    /** The new item always belongs to the logged-in user. */
    public void run(Session session) {
        prompter.println();
        prompter.println("=== List an item ===");
        // Plain ask, not askNonBlank: a blank name must reach the validator so it is rejected and logged
        String name = prompter.ask("Name: ");
        String description = prompter.ask("Description (optional): ");
        int costPerDay = prompter.askInt("Cost per day: ");

        ItemDomain item = items.createItem(session.userId(), name, description, costPerDay);
        prompter.println("Listed " + item.getItemName() + " at " + item.getCostPerDay() + " per day.");
    }
}
