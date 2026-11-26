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
import io.swagger.annotations.ApiParam;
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

@Api(tags = "账号与个人中心")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class FerryAccountController {
    private final FerryAccountService accounts;

    @PostMapping("/register")
    @ApiOperation("注册乘客")
    public Result<Long> register(@ApiParam("乘客注册信息") @RequestBody FerryRegistrationDTO input) {
        return Result.success(accounts.register(input));
    }

    @PostMapping("/login")
    @ApiOperation(value = "用户登录", notes = "登录成功后返回访问令牌")
    public Result<FerryLoginVO> login(
            @ApiParam("登录信息") @RequestBody FerryLoginDTO input,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return Result.success(accounts.login(input));
    }

    @GetMapping("/me")
    @ApiOperation("查询个人信息")
    public Result<FerryUserVO> me() {
        return Result.success(accounts.profile(BaseContext.getCurrentId()));
    }

    @PutMapping("/me")
    @ApiOperation("更新个人信息")
    public Result<Void> updateMe(@ApiParam("个人资料") @RequestBody FerryProfileUpdateDTO input) {
        accounts.updateSelf(BaseContext.getCurrentId(), input);
        return Result.success();
    }

    @PutMapping("/me/password")
    @ApiOperation(value = "修改密码", notes = "修改密码时校验原密码")
    public Result<Void> changePassword(@ApiParam("密码信息") @RequestBody FerryPasswordDTO input) {
        accounts.changePassword(BaseContext.getCurrentId(), input);
        return Result.success();
    }

    @PostMapping("/logout")
    @ApiOperation("退出登录")
    public Result<Void> logout(@ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_TOKEN_HASH) String tokenHash) {
        accounts.logout(tokenHash);
        return Result.success();
    }
}
