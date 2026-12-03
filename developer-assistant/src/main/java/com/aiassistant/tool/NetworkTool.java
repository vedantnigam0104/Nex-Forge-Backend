package com.aiassistant.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IPv4 subnet calculations and HTTP status code reference.
 */
@Component
public class NetworkTool {

    private static final Pattern CIDR = Pattern.compile(
            "^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})(?:/(\\d{1,2}))?$");

    private static final Map<Integer, String> HTTP_STATUS = Map.ofEntries(
            Map.entry(100, "Continue - the server received the request headers; the client may send the body."),
            Map.entry(101, "Switching Protocols - the server is switching protocol, for example to WebSocket."),
            Map.entry(102, "Processing - the server is still working on the request (WebDAV)."),
            Map.entry(103, "Early Hints - preliminary headers so the browser can start preloading."),
            Map.entry(200, "OK - the request succeeded."),
            Map.entry(201, "Created - a new resource was created, usually after POST or PUT."),
            Map.entry(202, "Accepted - the request was accepted but is not processed yet."),
            Map.entry(204, "No Content - success with no response body, common for DELETE."),
            Map.entry(206, "Partial Content - only part of the resource is returned (range request)."),
            Map.entry(301, "Moved Permanently - the resource has a new permanent URL."),
            Map.entry(302, "Found - temporary redirect to another URL."),
            Map.entry(303, "See Other - the result is at another URL and should be fetched with GET."),
            Map.entry(304, "Not Modified - the cached copy is still valid."),
            Map.entry(307, "Temporary Redirect - redirect that keeps the HTTP method."),
            Map.entry(308, "Permanent Redirect - permanent redirect that keeps the HTTP method."),
            Map.entry(400, "Bad Request - the server cannot understand the request, often malformed syntax or invalid JSON."),
            Map.entry(401, "Unauthorized - authentication is missing or invalid."),
            Map.entry(403, "Forbidden - authenticated, but not allowed to access this resource."),
            Map.entry(404, "Not Found - the resource does not exist at this URL."),
            Map.entry(405, "Method Not Allowed - the HTTP method is not supported for this resource."),
            Map.entry(406, "Not Acceptable - the server cannot produce a response matching the Accept headers."),
            Map.entry(408, "Request Timeout - the server timed out waiting for the request."),
            Map.entry(409, "Conflict - the request conflicts with the current state, such as a duplicate or version clash."),
            Map.entry(410, "Gone - the resource was deleted permanently."),
            Map.entry(411, "Length Required - a Content-Length header is required."),
            Map.entry(412, "Precondition Failed - a condition in the request headers was not met."),
            Map.entry(413, "Payload Too Large - the request body exceeds the server's limit."),
            Map.entry(414, "URI Too Long - the URL is longer than the server accepts."),
            Map.entry(415, "Unsupported Media Type - the request Content-Type is not supported."),
            Map.entry(416, "Range Not Satisfiable - the requested byte range is invalid."),
            Map.entry(418, "I'm a teapot - a joke status from RFC 2324."),
            Map.entry(422, "Unprocessable Content - the syntax is valid but the data failed validation."),
            Map.entry(423, "Locked - the resource is locked (WebDAV)."),
            Map.entry(425, "Too Early - the server will not risk processing a replayable request."),
            Map.entry(426, "Upgrade Required - the client must switch to a different protocol."),
            Map.entry(428, "Precondition Required - the request must be conditional."),
            Map.entry(429, "Too Many Requests - rate limit exceeded; retry later."),
            Map.entry(431, "Request Header Fields Too Large - the headers are too big."),
            Map.entry(451, "Unavailable For Legal Reasons - blocked for legal reasons."),
            Map.entry(500, "Internal Server Error - an unexpected server-side failure."),
            Map.entry(501, "Not Implemented - the server does not support this functionality."),
            Map.entry(502, "Bad Gateway - a gateway or proxy got an invalid response from the upstream server."),
            Map.entry(503, "Service Unavailable - the server is overloaded or down for maintenance."),
            Map.entry(504, "Gateway Timeout - a gateway or proxy timed out waiting for the upstream server."),
            Map.entry(505, "HTTP Version Not Supported - the HTTP version is not supported."),
            Map.entry(507, "Insufficient Storage - the server cannot store what the request needs (WebDAV)."),
            Map.entry(508, "Loop Detected - the server found an infinite loop (WebDAV)."),
            Map.entry(511, "Network Authentication Required - network login is needed, such as a captive portal.")
    );

    @Tool("Calculates IPv4 subnet details from CIDR notation such as "
            + "192.168.1.10/24: network address, broadcast address, netmask, "
            + "usable host range and number of hosts.")
    public String cidrInfo(
            @P("IPv4 address with prefix length, for example 10.0.0.0/16") String cidr) {

        if (cidr == null || cidr.isBlank()) {
            return "Error: the CIDR is empty.";
        }

        if (cidr.contains(":")) {
            return "Error: only IPv4 addresses are supported.";
        }

        Matcher matcher = CIDR.matcher(cidr.trim());

        if (!matcher.matches()) {
            return "Error: '" + cidr.trim() + "' is not valid IPv4 CIDR notation "
                    + "(example: 192.168.1.0/24).";
        }

        long address = 0;

        for (int i = 1; i <= 4; i++) {
            int octet = Integer.parseInt(matcher.group(i));

            if (octet > 255) {
                return "Error: each IPv4 octet must be between 0 and 255.";
            }

            address = (address << 8) | octet;
        }

        int prefix = matcher.group(5) == null ? 32 : Integer.parseInt(matcher.group(5));

        if (prefix > 32) {
            return "Error: the prefix length must be between 0 and 32.";
        }

        long mask = prefix == 0 ? 0 : (0xFFFFFFFFL << (32 - prefix)) & 0xFFFFFFFFL;
        long network = address & mask;
        long broadcast = network | (~mask & 0xFFFFFFFFL);
        long total = 1L << (32 - prefix);

        long usable;
        long first;
        long last;

        if (prefix == 32) {
            usable = 1;
            first = network;
            last = network;
        } else if (prefix == 31) {
            usable = 2;
            first = network;
            last = broadcast;
        } else {
            usable = total - 2;
            first = network + 1;
            last = broadcast - 1;
        }

        return "CIDR: " + ip(address) + "/" + prefix + "\n"
                + "Netmask: " + ip(mask) + "\n"
                + "Wildcard mask: " + ip(~mask & 0xFFFFFFFFL) + "\n"
                + "Network address: " + ip(network) + "\n"
                + "Broadcast address: " + ip(broadcast) + "\n"
                + "Usable host range: " + ip(first) + " - " + ip(last) + "\n"
                + "Total addresses: " + total + "\n"
                + "Usable hosts: " + usable + "\n"
                + "Address type: " + addressType(address);
    }

    @Tool("Explains an HTTP status code: its name, meaning and typical cause.")
    public String explainHttpStatus(
            @P("The HTTP status code, for example 404") int code) {

        if (code < 100 || code > 599) {
            return "Error: HTTP status codes are between 100 and 599.";
        }

        String known = HTTP_STATUS.get(code);

        if (known != null) {
            return code + " " + known;
        }

        String category = switch (code / 100) {
            case 1 -> "informational";
            case 2 -> "success";
            case 3 -> "redirection";
            case 4 -> "client error";
            default -> "server error";
        };

        return code + " is not a standard HTTP status code. Codes in the "
                + (code / 100) + "xx range are " + category + " responses.";
    }

    // ----------------------------------------------------------- helpers

    private String ip(long value) {
        return ((value >> 24) & 255) + "." + ((value >> 16) & 255) + "."
                + ((value >> 8) & 255) + "." + (value & 255);
    }

    private String addressType(long address) {

        long a = (address >> 24) & 255;
        long b = (address >> 16) & 255;

        if (a == 10 || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168)) {
            return "private (RFC 1918)";
        }

        if (a == 127) {
            return "loopback";
        }

        if (a == 169 && b == 254) {
            return "link-local";
        }

        if (a == 100 && b >= 64 && b <= 127) {
            return "carrier-grade NAT (shared address space)";
        }

        if (a == 0 || a >= 224) {
            return "reserved or multicast";
        }

        return "public";
    }
}