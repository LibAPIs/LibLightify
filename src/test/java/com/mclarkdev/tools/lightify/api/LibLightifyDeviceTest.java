package com.mclarkdev.tools.lightify.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Color;

import org.junit.Test;

public class LibLightifyDeviceTest {
	@Test
	public void decodesGatewayDeviceRecord() {
		byte[] data = new byte[42];
		for (int i = 0; i < 8; i++) {
			data[i + 2] = (byte) i;
		}
		data[10] = 0x0A;
		data[15] = 2;
		data[18] = 1;
		data[20] = (byte) 0xAC;
		data[21] = 0x0D;
		data[22] = (byte) 0xFF;
		LibLightifyDevice device = new LibLightifyDevice(data);
		assertEquals("0706050403020100", device.getMac());
		assertTrue(device.isOnline());
		assertTrue(device.getPoweredOn());
		assertEquals(3500, device.getTemperature());
		assertEquals(Color.RED, device.getColor());
	}
}
