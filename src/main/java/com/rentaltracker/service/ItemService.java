package com.rentaltracker.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.rentaltracker.domain.ItemDomain;
import com.rentaltracker.domain.enums.ItemStatus;
import com.rentaltracker.logging.AppLogger;
import com.rentaltracker.logging.LogEvents;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactor;
import com.rentaltracker.repository.exception.NotFoundException;
import com.rentaltracker.service.exception.BusinessRuleException;
import com.rentaltracker.service.exception.ValidationException;
import com.rentaltracker.service.validation.ItemValidator;
import com.rentaltracker.service.exception.NotOwnerException;

public class ItemService {

    private final ItemRepository itemRepository;
    private final RentalRepository rentals;
    private final UserService users;
    private final Transactor tx;
    private final AppLogger logger;

    public ItemService(ItemRepository itemRepository, RentalRepository rentals,
                       UserService users, Transactor tx, AppLogger logger) {
        this.itemRepository = itemRepository;
        this.rentals = rentals;
        this.users = users;
        this.tx = tx;
        this.logger = logger;
    }

    // ---------- create ----------

    /**
     * Listing an item makes it available.
     * Every field is checked by ItemValidator first, so a rejected input never reaches the database.
     *
     * @throws ValidationException if any field breaks a rule (blank name, negative cost, ...)
     */
    public ItemDomain createItem(int ownerId, String itemName, String description, int costPerDay) {
        String name;
        String cleanDescription;
        try {
            ItemValidator.validateOwnerId(ownerId);
            // The validator returns the cleaned-up (trimmed) text, so we store exactly what was checked
            name = ItemValidator.validateName(itemName);
            cleanDescription = ItemValidator.validateDescription(description);
            ItemValidator.validateCostPerDay(costPerDay);
        } catch (ValidationException e) {
            throw Refusals.invalid(e, logger);
        }

        ItemDomain item = new ItemDomain();
        item.setOwnerId(ownerId);
        item.setItemName(name);
        item.setDescription(cleanDescription);
        item.setCostPerDay(costPerDay);
        item.setStatus(ItemStatus.available);
        item.setCreatedAt(LocalDateTime.now());

        itemRepository.save(item);
        logger.info(LogEvents.ITEM_LISTED, "item_id", item.getItemId(), "owner_id", ownerId);
        return item;
    }

    // ---------- read ----------

    public Optional<ItemDomain> getItemById(int itemId) {
        try {
            ItemValidator.validateItemId(itemId);
        } catch (ValidationException e) {
            throw Refusals.invalid(e, logger);
        }
        return itemRepository.findByItemId(itemId);
    }

    public ItemDomain requireItemById(int itemId) {
        return getItemById(itemId)
                .orElseThrow(() -> new NotFoundException("Item not found: " + itemId));
    }

    public List<ItemDomain> getItemsByOwner(int ownerId) {
        try {
            ItemValidator.validateOwnerId(ownerId);
        } catch (ValidationException e) {
            throw Refusals.invalid(e, logger);
        }
        return itemRepository.findAll().stream()
                .filter(i -> i.getOwnerId() == ownerId)
                .toList();
    }

    /** The item plus the owner's username, for the detail view. */
    public ItemDetail getItemDetail(int itemId) {
        ItemDomain item = requireItemById(itemId);
        String owner = users.getUser(item.getOwnerId()).getUsername();
        return new ItemDetail(item, owner);
    }

    // ---------- status changes ----------

    /**
     * Available or rented becomes unlisted. A rented item stays out until it is returned.
     * Only the owner may do this, whatever the screen offered.
     *
     * @throws NotOwnerException if actorId does not own the item
     */
    public ItemDomain delist(int actorId, int itemId) {
        return tx.inTransaction(() -> {
            ItemDomain item = requireItemById(itemId);
            Ownership.requireOwner(item, actorId, "delist",
                    "You can only delist your own items.", logger);
            moveTo(item, ItemStatus.unlisted, "delist", actorId);
            itemRepository.update(item);
            return item;
        });
    }

    /**
     * Unlisted becomes available, unless the item is still out on a rental.
     * Only the owner may do this, and ownership is checked before anything about the
     * item's state is revealed.
     *
     * @throws NotOwnerException if actorId does not own the item
     */
    public ItemDomain relist(int actorId, int itemId) {
        return tx.inTransaction(() -> {
            ItemDomain item = requireItemById(itemId);
            Ownership.requireOwner(item, actorId, "relist",
                    "You can only relist your own items.", logger);
            if (rentals.findActiveByItem(itemId).isPresent()) {
                throw Refusals.broken(logger,
                        "Item is still out on a rental. Confirm the return first: " + item.getItemName(),
                        "relist", "still_rented", "actor_id", actorId, "item_id", itemId);
            }
            moveTo(item, ItemStatus.available, "relist", actorId);
            itemRepository.update(item);
            return item;
        });
    }

    private void moveTo(ItemDomain item, ItemStatus next, String action, int actorId) {
        if (!item.getStatus().canTransitionTo(next)) {
            throw Refusals.broken(logger,
                    "Cannot change " + item.getItemName() + " from " + item.getStatus() + " to " + next,
                    action, "bad_transition", "actor_id", actorId, "item_id", item.getItemId(),
                    "from", item.getStatus(), "to", next);
        }
        item.setStatus(next);
    }
}