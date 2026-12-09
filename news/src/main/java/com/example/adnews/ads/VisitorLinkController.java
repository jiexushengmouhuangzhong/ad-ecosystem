package com.example.adnews.ads;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/preferences/ad-link")
public class VisitorLinkController {
    private static final String ALIAS = VisitorLinkController.class.getName() + ".alias";
    private final PlatformClient platform;

    public VisitorLinkController(PlatformClient platform) {
        this.platform = platform;
    }

    @GetMapping
    ResponseEntity<Map<String, Boolean>> state(HttpServletRequest request) {
        return status(visitorAlias(request) != null);
    }

    @PostMapping
    ResponseEntity<Map<String, Boolean>> redeem(@Valid @RequestBody LinkRequest link, HttpServletRequest request) {
        if (visitorAlias(request) != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先解除现有关联。");
        }
        String alias = platform.redeem(link.code().trim()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "关联未成功，请确认授权码，稍后重试。"));
        request.getSession(true).setAttribute(ALIAS, alias);
        return status(true);
    }

    @DeleteMapping
    ResponseEntity<Map<String, Boolean>> revoke(HttpServletRequest request) {
        String alias = visitorAlias(request);
        if (alias != null) {
            request.getSession(false).removeAttribute(ALIAS);
            platform.revoke(alias);
        }
        return status(false);
    }

    static String visitorAlias(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : (String) session.getAttribute(ALIAS);
    }

    private static ResponseEntity<Map<String, Boolean>> status(boolean linked) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("linked", linked));
    }

    record LinkRequest(@NotBlank @Size(max = 200) String code) {
    }
}
