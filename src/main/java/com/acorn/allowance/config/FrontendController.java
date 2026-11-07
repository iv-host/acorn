package com.acorn.allowance.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class FrontendController {
    @GetMapping({"/", "/auth/callback"})
    public String application() {
        return "forward:/index.html";
    }
}
