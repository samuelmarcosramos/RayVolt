package com.rayvolt.backend.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class FrontendRouteController {
    @GetMapping("/availability")
    public String availability() { return "forward:/index.html"; }
}
