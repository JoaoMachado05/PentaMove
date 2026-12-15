package pt.pentamove.backend.vehicle;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
public class VehicleController {
    private final VehiclePositions positions;

    public VehicleController(VehiclePositions positions) {
        this.positions = positions;
    }

    @GetMapping("/api/vehicles")
    public ResponseEntity<VehiclePositions.Result> vehicles(@RequestParam String lineId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(positions.forLine(lineId, Instant.now()));
    }
}
