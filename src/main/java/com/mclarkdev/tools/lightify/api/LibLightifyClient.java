package com.mclarkdev.tools.lightify.api;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;

import com.mclarkdev.tools.libextras.LibExtrasStrings;

/**
 * LibLightify // LibLightifyClient
 */
public class LibLightifyClient {

	private final String gatewayIP;

	private final int gatewayPort;

	private final Socket socket;

	/**
	 * Opens a TCP connection to the gateway on port 4000.
	 *
	 * @param gatewayIP gateway host name or IP address
	 * @throws IOException if the host cannot be resolved or the connection fails
	 */
	public LibLightifyClient(String gatewayIP) throws IOException {

		this(gatewayIP, 4000);
	}

	/**
	 * Opens a TCP connection to the gateway.
	 *
	 * @param gatewayIP gateway host name or IP address
	 * @param gatewayPort TCP port on the gateway
	 * @throws IOException if the host cannot be resolved or the connection fails
	 */
	public LibLightifyClient(String gatewayIP, int gatewayPort) throws IOException {

		this.gatewayIP = gatewayIP;
		this.gatewayPort = gatewayPort;

		// establish a connection or throw
		this.socket = new Socket(gatewayIP, gatewayPort);
	}

	/**
	 * Returns the configured gateway host name or IP address supplied to the constructor.
	 *
	 * @return host name or IP address supplied to the constructor
	 */
	public String getGatewayIP() {

		return gatewayIP;
	}

	/**
	 * Returns the configured gateway TCP port.
	 *
	 * @return TCP port
	 */
	public int getGatewayPort() {

		return gatewayPort;
	}

	/**
	 * Returns the configured gateway address in {@code host:port} form.
	 *
	 * @return address in {@code host:port} form
	 */
	public String getGatewayAddress() {

		return getGatewayIP() + ":" + getGatewayPort();
	}

	/**
	 * Turn off all lights.
	 */
	public void blackout() {

		LibLightifyDevice[] devices;
		try {

			devices = getDevices();
		} catch (Exception e) {
			return;
		}

		// get all devices
		for (LibLightifyDevice device : devices) {

			// skip disconnected devices
			if (!device.isOnline()) {
				continue;
			}

			// skip if power state not available
			if (!device.supports(LibLightifyCapability.POWER)) {
				continue;
			}

			// skip if already turned off
			if (!device.getPoweredOn()) {
				continue;
			}

			try {

				// turn off
				setDevicePowerState(device, false);
			} catch (Exception e) {
			}
		}
	}

	/**
	 * Disconnect the client from the gateway.
	 */
	public void disconnect() {

		try {

			// close socket
			socket.close();
		} catch (Exception e) {
		}
	}

	/**
	 * Writes a command and polls for incoming data for up to 30 seconds.
	 * Performs one read without checking framing or interpreting a status code.
	 *
	 * @param command complete command bytes to send
	 * @return response buffer sized to the bytes reported available before the read
	 * @throws SocketTimeoutException if no data becomes available before the timeout
	 * @throws Exception if socket I/O fails or the polling thread is interrupted
	 */
	public byte[] sendCommand(byte[] command) throws Exception {

		// write command to socket
		socket.getOutputStream().write(command);

		// current time
		long timeout = 30 * 1000;
		long timeStart = System.currentTimeMillis();

		// wait for response or timeout
		while (socket.getInputStream().available() == 0) {

			if (System.currentTimeMillis() > (timeStart + timeout)) {

				throw new SocketTimeoutException("Failed to receive response for command.");
			}

			// release some cycles
			Thread.sleep(25);
		}

		// count number of bytes available
		int available = socket.getInputStream().available();
		byte[] response = new byte[available];

		// read the response
		socket.getInputStream().read(response);

		// return the response
		return response;
	}

	/**
	 * Get a list of known devices from the gateway.
	 * 
	 * @return an array of devices
	 * @throws Exception failure fetching devices
	 */
	public LibLightifyDevice[] getDevices() throws Exception {

		return getDevices(null);
	}

	/**
	 * Get a list of known devices from the gateway whose name contains the provided
	 * string.
	 * 
	 * @param contains filter string
	 * @return devices matching filter string
	 * @throws Exception failure fetching devices
	 */
	public LibLightifyDevice[] getDevices(String contains) throws Exception {

		// base command
		byte[] command = { 0x0B, 0x00, 0x00, 0x13, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00 };

		// get response
		byte[] response = sendCommand(command);

		// get number of devices
		int deviceCount = response[9];

		ArrayList<LibLightifyDevice> devices = new ArrayList<>();

		for (int x = 0; x < deviceCount; x++) {

			// holder for device data
			byte[] deviceData = new byte[50];

			// data offset
			int start = 11 + (50 * x);

			// copy from blob to new
			System.arraycopy(response, start, deviceData, 0, 50);

			// build device object with blob
			LibLightifyDevice device = new LibLightifyDevice(deviceData);

			// if no match pattern
			if (contains == null || contains.equals("")) {

				// add to lsit
				devices.add(device);
			} else {

				// else check if name matches
				if (device.getName().contains(contains)) {

					// and add to lsit
					devices.add(device);
				}
			}
		}

		// return list of devices as array
		return devices.toArray(new LibLightifyDevice[devices.size()]);
	}

	/**
	 * Requests a power change. The client does not interpret the reply
	 * or verify the resulting device state.
	 *
	 * @param device target device from the gateway list
	 * @param poweredOn {@code true} for on, {@code false} for off
	 * @return {@code true} when {@link #sendCommand(byte[])} returns normally
	 * @throws IllegalArgumentException if the device lacks this capability
	 * @throws Exception if the command times out, I/O fails or the wait is interrupted
	 */
	public boolean setDevicePowerState(LibLightifyDevice device, boolean poweredOn) throws Exception {

		// fail if unsupported
		if (!device.supports(LibLightifyCapability.POWER)) {

			throw new IllegalArgumentException("Device does not support power states.");
		}

		// base command
		byte[] command = { 0x0F, 0x00, 0x00, 0x32, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, //
				0x00 };

		// get and reverse mac - convert to bytes
		byte[] rmacBytes = LibExtrasStrings.hexToBytes(//
				LibExtrasStrings.reverseString(device.getMac(), 2));

		// copy rmac into command
		System.arraycopy(rmacBytes, 0, command, 8, 8);

		// get desired state
		byte state = poweredOn ? (byte) 0x01 : (byte) 0x00;

		// update state in command
		command[command.length - 1] = state;

		// get response from command
		byte[] response = sendCommand(command);

		// TODO parse response
		return true;
	}

	/**
	 * Requests a brightness change. The client does not interpret the reply
	 * or verify the resulting device state.
	 *
	 * @param device target device from the gateway list
	 * @param brightness level from 0 to 255 inclusive
	 * @return {@code true} when {@link #sendCommand(byte[])} returns normally
	 * @throws IllegalArgumentException if the device lacks this capability or the level is outside 0 to 255
	 * @throws Exception if the command times out, I/O fails or the wait is interrupted
	 */
	public boolean setDeviceBrightness(LibLightifyDevice device, int brightness) throws Exception {

		// fail if unsupported
		if (!device.supports(LibLightifyCapability.BRIGHTNESS)) {

			throw new IllegalArgumentException("Device does not support brightness levels.");
		}

		// fail if out of range
		if (brightness > 255 || brightness < 0) {

			throw new IllegalArgumentException("Requested value is out of range.");
		}

		// base command
		byte[] command = { 0x11, 0x00, 0x00, 0x31, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00 };

		// get and reverse mac - convert to bytes
		byte[] rmacBytes = LibExtrasStrings.hexToBytes(//
				LibExtrasStrings.reverseString(device.getMac(), 2));

		// copy rmac into command
		System.arraycopy(rmacBytes, 0, command, 8, 8);

		// brightness
		command[16] = (byte) brightness;

		// transition time
		command[17] = 0x05;

		// get response from command
		byte[] response = sendCommand(command);

		// TODO parse response

		return true;
	}

	/**
	 * Requests a color temperature change. The client does not interpret the reply
	 * or verify the resulting device state.
	 *
	 * @param device target device from the gateway list
	 * @param temp temperature in kelvin from 1500 to 6500 inclusive
	 * @return {@code true} when {@link #sendCommand(byte[])} returns normally
	 * @throws IllegalArgumentException if the device lacks this capability or the temperature is out of range
	 * @throws Exception if the command times out, I/O fails or the wait is interrupted
	 */
	public boolean setDeviceTemperature(LibLightifyDevice device, int temp) throws Exception {

		// fail if unsupported
		if (!device.supports(LibLightifyCapability.TEMPERATURE)) {

			throw new IllegalArgumentException("Device does not support temperatures.");
		}

		// fail if out of range
		if (temp > 6500 || temp < 1500) {

			throw new IllegalArgumentException("Requested value is out of range.");
		}

		// base command
		byte[] command = { 0x12, 0x00, 0x00, 0x33, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00, 0x00 };

		// get and reverse mac - convert to bytes
		byte[] rmacBytes = LibExtrasStrings.hexToBytes(//
				LibExtrasStrings.reverseString(device.getMac(), 2));

		// copy rmac into command
		System.arraycopy(rmacBytes, 0, command, 8, 8);

		command[16] = (byte) (temp & 0xFF);
		command[17] = (byte) ((temp >> 8) & 0xFF);

		// transition time
		command[18] = 0x05;

		// get response from command
		byte[] response = sendCommand(command);

		// TODO parse response

		return true;
	}

	/**
	 * Requests an RGB color change. The client does not interpret the reply
	 * or verify the resulting device state.
	 *
	 * @param device target device from the gateway list
	 * @param r red component (low eight bits)
	 * @param g green component (low eight bits)
	 * @param b blue component (low eight bits)
	 * @return {@code true} when {@link #sendCommand(byte[])} returns normally
	 * @throws IllegalArgumentException if the device lacks this capability
	 * @throws Exception if the command times out, I/O fails or the wait is interrupted
	 */
	public boolean setDeviceColor(LibLightifyDevice device, int r, int g, int b) throws Exception {

		// fail if unsupported
		if (!device.supports(LibLightifyCapability.COLOR)) {

			throw new IllegalArgumentException("Device does not support colors.");
		}

		// base command
		byte[] command = { 0x14, 0x00, 0x00, 0x36, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, //
				0x00, 0x00, 0x00, 0x00, 0x00, 0x00 };

		// get and reverse mac - convert to bytes
		byte[] rmacBytes = LibExtrasStrings.hexToBytes(//
				LibExtrasStrings.reverseString(device.getMac(), 2));

		// copy rmac into command
		System.arraycopy(rmacBytes, 0, command, 8, 8);

		command[16] = (byte) r;
		command[17] = (byte) g;
		command[18] = (byte) b;

		command[20] = 0x05;

		// get response from command
		byte[] response = sendCommand(command);

		// TODO parse response

		return true;
	}

	// do color cycle : 11 00 00 D5 00 00 00 00 hh hh hh hh hh hh hh hh ss tt tt
}
