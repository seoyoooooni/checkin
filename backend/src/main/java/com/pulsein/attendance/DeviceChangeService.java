package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import com.pulsein.common.ApiException;
import com.pulsein.common.Hashing;
import com.pulsein.user.Role;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeviceChangeService {

    private final DeviceRepository devices;
    private final DeviceChangeRequestRepository requests;
    private final UserRepository users;

    public DeviceChangeService(DeviceRepository devices, DeviceChangeRequestRepository requests,
                               UserRepository users) {
        this.devices = devices;
        this.requests = requests;
        this.users = users;
    }

    public record RequestResult(String status) {
    }

    public record PendingDto(String id, String userId, String number, String name, Instant createdAt) {
    }

    @Transactional
    public RequestResult request(AuthUser user, String deviceId) {
        if (user.role() != Role.STUDENT) {
            throw ApiException.forbidden();
        }
        if (deviceId == null || deviceId.isBlank()) {
            throw ApiException.badRequest("기기 정보를 읽지 못했어요");
        }
        String hash = Hashing.sha256(deviceId);
        Optional<Device> current = devices.findByUserId(user.id());
        if (current.isEmpty()) {
            devices.save(new Device(user.id(), hash));
            return new RequestResult("REGISTERED");
        }
        if (current.get().matches(hash)) {
            throw ApiException.conflict("이미 이 기기로 등록돼 있어요");
        }
        requests.findFirstByUserIdAndStatus(user.id(), DeviceChangeRequest.Status.PENDING)
                .ifPresentOrElse(r -> r.replaceDevice(hash), () -> requests.save(new DeviceChangeRequest(user.id(),
                        hash)));
        return new RequestResult(DeviceChangeRequest.Status.PENDING.name());
    }

    @Transactional(readOnly = true)
    public List<PendingDto> pending() {
        List<DeviceChangeRequest> list = requests.findByStatusOrderByCreatedAtAsc(DeviceChangeRequest.Status.PENDING);
        Map<Long, User> byId = users.findAllById(list.stream().map(DeviceChangeRequest::getUserId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return list.stream()
                .map(r -> {
                    User u = byId.get(r.getUserId());
                    return new PendingDto(String.valueOf(r.getId()), String.valueOf(r.getUserId()),
                            u == null ? "" : u.getNumber(), u == null ? "" : u.getName(), r.getCreatedAt());
                })
                .toList();
    }

    @Transactional
    public void decide(Long requestId, boolean approve, AuthUser admin) {
        DeviceChangeRequest request = requests.findById(requestId)
                .orElseThrow(() -> ApiException.notFound("요청을 찾을 수 없어요"));
        if (request.getStatus() != DeviceChangeRequest.Status.PENDING) {
            throw ApiException.conflict("이미 처리한 요청이에요");
        }
        if (approve) {
            devices.findByUserId(request.getUserId()).ifPresentOrElse(
                    d -> d.changeHash(request.getDeviceHash()),
                    () -> devices.save(new Device(request.getUserId(), request.getDeviceHash())));
        }
        request.decide(approve, admin.id());
    }
}
