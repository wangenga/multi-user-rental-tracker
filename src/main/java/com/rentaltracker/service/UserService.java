package com.rentaltracker.service;

import com.rentaltracker.domain.User;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.repository.exception.NotFoundException;
import com.rentaltracker.service.exception.ValidationException;
import com.rentaltracker.service.validation.UserValidator;

public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Looks a user up by id. Used by ItemService to show an item owner's username.
     *
     * @throws ValidationException if the id is 0 or less (rejected before any database lookup)
     * @throws NotFoundException   if no user has this id
     */
    public User getUser(long id) {
        UserValidator.validateId(id);
        return userRepository.findById(id);
    }
}
