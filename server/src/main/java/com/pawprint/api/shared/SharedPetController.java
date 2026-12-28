package com.pawprint.api.shared;

import com.pawprint.api.auth.AuthService;
import com.pawprint.api.common.ApiResponse;
import com.pawprint.api.user.User;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 共享养宠与图片同步接口，统一挂在 /api/shared 下。
 */
@RestController
@RequestMapping("/api/shared")
public class SharedPetController {

    private final AuthService authService;
    private final SharedPetService sharedService;

    public SharedPetController(AuthService authService, SharedPetService sharedService) {
        this.authService = authService;
        this.sharedService = sharedService;
    }

    @PostMapping("/pets/enable")
    public ApiResponse<Map<String, Object>> enableSharing(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.enableSharing(user, body));
    }

    @PostMapping("/pets/join")
    public ApiResponse<Map<String, Object>> joinByCode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        String code = body == null ? "" : String.valueOf(body.getOrDefault("shareCode", ""));
        return ApiResponse.ok(sharedService.joinByCode(user, code));
    }

    @GetMapping("/pets")
    public ApiResponse<Map<String, Object>> listMySharedPets(
            @RequestHeader(value = "Authorization", required = false) String auth) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.listMySharedPets(user));
    }

    @GetMapping("/pets/{petId}")
    public ApiResponse<Map<String, Object>> getPetSnapshot(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.getPetSnapshot(user, petId));
    }

    @PostMapping("/pets/{petId}/update")
    public ApiResponse<Map<String, Object>> updatePet(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.updatePet(user, petId, body));
    }

    @PostMapping("/pets/{petId}/records")
    public ApiResponse<Map<String, Object>> addRecord(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.addRecord(user, petId, body));
    }

    @PostMapping("/pets/{petId}/records/{recordId}/update")
    public ApiResponse<Map<String, Object>> updateRecord(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @PathVariable("recordId") long recordId,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.updateRecord(user, petId, recordId, body));
    }

    @PostMapping("/pets/{petId}/records/{recordId}/delete")
    public ApiResponse<Map<String, Object>> deleteRecord(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @PathVariable("recordId") long recordId) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.deleteRecord(user, petId, recordId));
    }

    @PostMapping("/pets/{petId}/photos")
    public ApiResponse<Map<String, Object>> addPhoto(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.addPhoto(user, petId, body));
    }

    @PostMapping("/pets/{petId}/photos/{photoId}/delete")
    public ApiResponse<Map<String, Object>> deletePhoto(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @PathVariable("photoId") long photoId) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.deletePhoto(user, petId, photoId));
    }

    @PostMapping("/pets/{petId}/photos/{photoId}/comments")
    public ApiResponse<Map<String, Object>> addComment(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @PathVariable("photoId") long photoId,
            @RequestBody Map<String, Object> body) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.addComment(user, petId, photoId, body));
    }

    @PostMapping("/pets/{petId}/photos/{photoId}/comments/{commentId}/delete")
    public ApiResponse<Map<String, Object>> deleteComment(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId,
            @PathVariable("photoId") long photoId,
            @PathVariable("commentId") long commentId) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.deleteComment(user, petId, photoId, commentId));
    }

    @PostMapping("/pets/{petId}/leave")
    public ApiResponse<Map<String, Object>> leaveSharing(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("petId") long petId) {
        User user = requireUser(auth);
        return ApiResponse.ok(sharedService.leaveSharing(user, petId));
    }

    @GetMapping(value = "/files/{fileName}", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<byte[]> getFile(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable("fileName") String fileName) {
        User user = requireUser(auth);
        byte[] bytes = sharedService.loadUploadedFile(user, fileName);
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(bytes);
    }

    private User requireUser(String authorization) {
        String token = null;
        if (authorization != null) {
            String value = authorization.trim();
            if (value.regionMatches(true, 0, "Bearer ", 0, 7)) {
                token = value.substring(7).trim();
            } else {
                token = value;
            }
        }
        return authService.requireUser(token);
    }
}
