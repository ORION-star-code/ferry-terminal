package com.sky.ferry.controller;

import com.sky.context.BaseContext;
import com.sky.dto.FerryLoginDTO;
import com.sky.dto.FerryPasswordDTO;
import com.sky.dto.FerryProfileUpdateDTO;
import com.sky.dto.FerryRegistrationDTO;
import com.sky.ferry.security.FerryAccountInterceptor;
import com.sky.ferry.service.FerryAccountService;
import com.sky.result.Result;
import com.sky.vo.FerryLoginVO;
import com.sky.vo.FerryUserVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import springfox.documentation.annotations.ApiIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;

@Api(tags = "码头账号与个人中心")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class FerryAccountController {
    private final FerryAccountService accounts;

    @PostMapping("/register")
    @ApiOperation("注册乘客")
    public Result<Long> register(@RequestBody FerryRegistrationDTO input) {
        return Result.success(accounts.register(input));
    }

    @PostMapping("/login")
    @ApiOperation("登录并签发 Bearer 令牌")
    public Result<FerryLoginVO> login(@RequestBody FerryLoginDTO input, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return Result.success(accounts.login(input));
    }

    @GetMapping("/me")
    @ApiOperation("查询自己的资料")
    public Result<FerryUserVO> me() {
        return Result.success(accounts.profile(BaseContext.getCurrentId()));
    }

    @PutMapping("/me")
    @ApiOperation("更新自己的姓名与手机号")
    public Result<Void> updateMe(@RequestBody FerryProfileUpdateDTO input) {
        accounts.updateSelf(BaseContext.getCurrentId(), input);
        return Result.success();
    }

    @PutMapping("/me/password")
    @ApiOperation("验证原密码后更改密码")
    public Result<Void> changePassword(@RequestBody FerryPasswordDTO input) {
        accounts.changePassword(BaseContext.getCurrentId(), input);
        return Result.success();
    }

    @PostMapping("/logout")
    @ApiOperation("退出并撤销当前会话")
    public Result<Void> logout(
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_TOKEN_HASH) String tokenHash) {
        accounts.logout(tokenHash);
        return Result.success();
    }
}
