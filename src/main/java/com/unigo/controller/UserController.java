package com.unigo.controller;

import com.unigo.dto.LoginFormDTO;
import com.unigo.dto.Result;
import com.unigo.dto.UserDTO;
import com.unigo.service.UserService;
import com.unigo.utils.UserHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

@RestController
@RequestMapping("/user")
public class UserController {
    @Resource
    private UserService userService;

    @PostMapping("/login")
    public Result login(@RequestBody LoginFormDTO loginForm) {
        String token = userService.login(loginForm);
        return Result.ok(token);
    }

    @GetMapping("/me")
    public Result me() {
        return Result.ok(UserHolder.getUser());
    }

    @PostMapping("/register")
    public Result register(@RequestBody LoginFormDTO registerForm) {
        userService.register(registerForm);
        return Result.ok();
    }
}
