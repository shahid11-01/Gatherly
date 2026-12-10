package com.social.gatherly.dto.admin;

import com.social.gatherly.Enum.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

//관리자 유저 수정 요청
@Getter
@Setter
public class AdminUserUpdateRequest {
    @NotBlank(message = "이름을 입력해주세요")
    @Size(min = 2, max = 100, message = "이름은 2~100자여야 합니다")
    private String userName;

    @NotBlank(message = "이메일을 입력해주세요")
    @Email(message = "이메일 형식이 올바르지 않습니다")
    @Size(max = 100, message = "이메일은 100자 이하여야 합니다")
    private String email;

    @Size(max = 50, message = "전화번호는 50자 이하여야 합니다")
    private String userPhone;

    @NotNull(message = "권한을 선택해주세요")
    private Role role;
}
