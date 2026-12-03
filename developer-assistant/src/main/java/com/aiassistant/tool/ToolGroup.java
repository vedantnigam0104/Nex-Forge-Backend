package com.aiassistant.tool;

/**
 * Groups of tools. The router picks groups per request so the model is only
 * offered the tools that can be relevant.
 */
public enum ToolGroup {
    MATH,
    DATE_TIME,
    ENCODING,
    JSON,
    REGEX,
    CRON,
    NETWORK,
    TEXT
}