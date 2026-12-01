package com.icefishing.predictor;

import org.junit.Test;
import static org.junit.Assert.*;

public class WheelCalibrationTest {
    @Test public void findsWheelAndClassifiesTopPointerSector() {
        byte[] frame = new byte[WheelCalibration.WIDTH * WheelCalibration.HEIGHT * 3];
        for (int y=0; y<WheelCalibration.HEIGHT; y++) {
            for (int x=0; x<WheelCalibration.WIDTH; x++) {
                int dx=x-90, dy=y-132;
                boolean inside=dx*dx+dy*dy <= 91*91;
                int i=(y*WheelCalibration.WIDTH+x)*3;
                frame[i]=(byte)(inside?220:10);
                frame[i+1]=(byte)(inside?20:10);
                frame[i+2]=(byte)(inside?20:10);
            }
        }
        WheelCalibration.Geometry geometry=new WheelCalibration().locate(frame);
        assertNotNull("wheel geometry should be found",geometry);
        assertEquals(132f,geometry.cy,4f);
        ResultClassifier.Detection result=new ResultClassifier().classify(frame,geometry);
        assertNotNull("pointer samples should vote",result);
        assertEquals("HUGE REDS",result.category);
        assertTrue(result.confidence>=0.58f);
    }
}
