package com.sky.ferry.controller;

import com.sky.dto.FerryPasswordDTO;
import com.sky.dto.FerryStaffCreateDTO;
import com.sky.dto.FerryUserPageDTO;
import com.sky.dto.FerryUserUpdateDTO;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryAccountService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.vo.FerryUserVO;
import io.swagger.annotations.Api;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Api(tags = "码头管理员用户管理")
@RestController
@RequestMapping("/api/admin/users")
@RequireFerryRole(FerryRole.ADMIN)
@RequiredArgsConstructor
public class FerryUserAdminController {
    private final FerryAccountService accounts;

    @GetMapping
    public Result<PageResult<FerryUserVO>> page(FerryUserPageDTO query) {
        return Result.success(accounts.page(query));
    }

    @GetMapping("/{id}")
    public Result<FerryUserVO> get(@PathVariable long id) {
        return Result.success(accounts.profile(id));
    }

    @PostMapping
    public Result<Long> create(@RequestBody FerryStaffCreateDTO input) {
        return Result.success(accounts.createStaff(input));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable long id, @RequestBody FerryUserUpdateDTO input) {
        accounts.updateUser(id, input);
        return Result.success();
    }

    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(@PathVariable long id, @RequestBody FerryPasswordDTO input) {
        accounts.resetPassword(id, input.getNewPassword());
        return Result.success();
    }

    @PutMapping("/{id}/status")
    public Result<Void> setEnabled(@PathVariable long id, @RequestParam boolean enabled) {
        accounts.setEnabled(id, enabled);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable long id) {
        accounts.deleteUser(id);
        return Result.success();
    }
}
