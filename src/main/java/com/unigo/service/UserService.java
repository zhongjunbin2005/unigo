package com.unigo.service;

import com.unigo.dto.LoginFormDTO;

public interface UserService {
    String login(LoginFormDTO loginForm);

    void register(LoginFormDTO registerForm);
}
