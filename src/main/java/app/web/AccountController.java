package app.web;

import app.model.AccountInfo;
import app.security.AccountPrincipal;
import app.service.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/accounts")
class AccountController {
    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AccountInfo register(@Valid @RequestBody RegistrationRequest request) {
        return accounts.register(request.username(), request.password());
    }

    @GetMapping("/me")
    AccountInfo me(@AuthenticationPrincipal AccountPrincipal principal) {
        return new AccountInfo(principal.access().userId(), principal.getUsername(), principal.role());
    }

    record RegistrationRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.-]{2,39}") String username,
            @NotBlank @Size(min = 8, max = 128) String password) {
    }
}
