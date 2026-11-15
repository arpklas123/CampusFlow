import cv2
import numpy as np


class Preview:
    def __init__(self, rig=None, door=None):
        self.rig, self.door = rig, door

    def show(self, pair, result=None):
        panels = []
        for frame, camera in ((pair.a, self.rig.a if self.rig else None), (pair.b, self.rig.b if self.rig else None)):
            image = frame.image.copy()
            if camera and self.door:
                d = self.door
                corners = [d.origin - d.width_axis * d.width / 2, d.origin + d.width_axis * d.width / 2,
                           d.origin + d.width_axis * d.width / 2 + d.up * d.height,
                           d.origin - d.width_axis * d.width / 2 + d.up * d.height]
                pixels = np.round(camera.project(corners)).astype(np.int32)
                cv2.polylines(image, [pixels], True, (30, 170, 50), 2)
            for detection in frame.detections:
                box = detection.bbox.astype(int)
                cv2.rectangle(image, tuple(box[:2]), tuple(box[2:]), (170, 100, 20), 2)
                cv2.putText(image, f"ID {detection.local_id}", tuple(box[:2]), cv2.FONT_HERSHEY_SIMPLEX, .6, (0, 0, 200), 2)
                for x, y, score in detection.joints:
                    if score >= .5:
                        cv2.circle(image, (round(x), round(y)), 3, (0, 160, 0), -1)
            label = f"{frame.camera.upper()}  receive-time pair delta={pair.delta*1000:.1f}ms"
            cv2.putText(image, label, (12, 25), cv2.FONT_HERSHEY_SIMPLEX, .6, (0, 0, 0), 2)
            if result:
                summary = result["summary"]
                text = f"IN {summary['in_count']} OUT {summary['out_count']} occupancy {summary['occupancy']} [{summary['occupancy_quality']}]"
                cv2.putText(image, text, (12, 55), cv2.FONT_HERSHEY_SIMPLEX, .55, (0, 0, 220), 2)
            h, w = image.shape[:2]
            panels.append(cv2.resize(image, (640, max(1, round(h * 640 / w)))))
        cv2.imshow("CampusFlow vision | experimental | Q/Esc quit, S save calibration pair", np.hstack(panels))
        return cv2.waitKey(1) & 0xff

    def close(self):
        cv2.destroyAllWindows()
