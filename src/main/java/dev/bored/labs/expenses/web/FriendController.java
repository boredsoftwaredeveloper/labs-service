package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.security.CurrentUserService;
import dev.bored.labs.expenses.service.FriendService;
import dev.bored.labs.expenses.web.Dtos.FriendDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/friends")
public class FriendController {

    private final FriendService friends;
    private final CurrentUserService currentUser;

    public FriendController(FriendService friends, CurrentUserService currentUser) {
        this.friends = friends;
        this.currentUser = currentUser;
    }

    /** Everyone you share a group with, and the net balance between you and each of them. */
    @GetMapping
    public List<FriendDto> list() {
        return friends.list(currentUser.require());
    }
}
