package com.ssaid.changer.core;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

public final class AbxDecoder {

    private static final int TYPE_NULL = 0x10;
    private static final int TYPE_STRING = 0x20;
    private static final int TYPE_STRING_INTERNED = 0x30;
    private static final int TYPE_INT = 0x60;
    private static final int TYPE_INT_HEX = 0x70;
    private static final int TYPE_LONG = 0x80;
    private static final int TYPE_LONG_HEX = 0x90;
    private static final int TYPE_FLOAT = 0xA0;
    private static final int TYPE_DOUBLE = 0xB0;
    private static final int TYPE_BOOLEAN_TRUE = 0xC0;
    private static final int TYPE_BOOLEAN_FALSE = 0xD0;

    private static final int EVENT_START_DOCUMENT = 0;
    private static final int EVENT_END_DOCUMENT = 1;
    private static final int EVENT_START_TAG = 2;
    private static final int EVENT_END_TAG = 3;
    private static final int EVENT_TEXT = 4;
    private static final int EVENT_ATTRIBUTE = 15;

    private static final int MAX_DEPTH = 128;
    private static final int MAX_ELEMENTS = 1000000;
    private static final int MAX_INPUT_BYTES = 64 * 1024 * 1024;
    static final int MAX_INTERNED_STRINGS = 60000;
    static final int MAX_INTERNED_CHARS = 8 * 1024 * 1024;
    static final int MAX_ATTRIBUTES_PER_ELEMENT = 64;
    static final int MAX_TOTAL_TEXT_CHARS = 1024 * 1024;

    private static final class Limits {
        int internedChars;
        int totalTextChars;
    }

    private AbxDecoder() {}

    public static Document decode(byte[] data) throws Exception {
        if (data == null || data.length < 5
                || data.length > MAX_INPUT_BYTES
                || data[0] != 'A' || data[1] != 'B'
                || data[2] != 'X' || data[3] != 0) {
            throw new IOException("Not ABX data");
        }
        DataInputStream in = new DataInputStream(
                new ByteArrayInputStream(data, 4, data.length - 4));
        List<String> interned = new ArrayList<>();
        Limits limits = new Limits();
        DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        Document doc = factory.newDocumentBuilder().newDocument();
        Deque<Element> stack = new ArrayDeque<>();
        List<Element> roots = new ArrayList<>();
        boolean started = false;
        boolean ended = false;
        boolean attributeAllowed = false;
        int attributesOnElement = 0;
        int elements = 0;
        while (in.available() > 0) {
            int token = in.readUnsignedByte();
            int event = token & 0x0F;
            int type = token & 0xF0;
            if (event == EVENT_START_DOCUMENT) {
                if (started || !roots.isEmpty() || type != TYPE_NULL) {
                    throw new IOException("Bad ABX start document");
                }
                started = true;
            } else if (event == EVENT_END_DOCUMENT) {
                if (type != TYPE_NULL || !stack.isEmpty()
                        || roots.isEmpty()) {
                    throw new IOException("Bad ABX end document");
                }
                ended = true;
                break;
            } else if (event == EVENT_START_TAG) {
                if (!started) {
                    throw new IOException("ABX tag before document");
                }
                String name = readName(in, interned, limits, type);
                if (name.isEmpty() || stack.size() >= MAX_DEPTH
                        || ++elements > MAX_ELEMENTS) {
                    throw new IOException("Bad ABX element");
                }
                Element element = doc.createElement(name);
                if (stack.isEmpty()) {
                    roots.add(element);
                } else {
                    stack.peek().appendChild(element);
                }
                stack.push(element);
                attributeAllowed = true;
                attributesOnElement = 0;
            } else if (event == EVENT_END_TAG) {
                String name = readName(in, interned, limits, type);
                if (stack.isEmpty()
                        || !name.equals(stack.peek().getTagName())) {
                    throw new IOException("Mismatched ABX end tag");
                }
                stack.pop();
                attributeAllowed = false;
            } else if (event == EVENT_ATTRIBUTE) {
                if (stack.isEmpty() || !attributeAllowed) {
                    throw new IOException("ABX attribute outside tag");
                }
                if (++attributesOnElement
                        > MAX_ATTRIBUTES_PER_ELEMENT) {
                    throw new IOException(
                            "Too many ABX attributes on one element");
                }
                String name = readInterned(in, interned, limits);
                String value = readValue(in, interned, limits, type);
                Element element = stack.peek();
                if (name.isEmpty() || element.hasAttribute(name)) {
                    throw new IOException("Bad ABX attribute");
                }
                element.setAttribute(name, value);
            } else if (event == EVENT_TEXT) {
                String text = readValue(in, interned, limits, type);
                limits.totalTextChars += text.length();
                if (limits.totalTextChars > MAX_TOTAL_TEXT_CHARS) {
                    throw new IOException("Too much ABX text");
                }
                if (stack.isEmpty()) {
                    if (!text.trim().isEmpty()) {
                        throw new IOException(
                                "ABX text outside tag");
                    }
                } else {
                    stack.peek().appendChild(
                            doc.createTextNode(text));
                }
                attributeAllowed = false;
            } else {
                throw new IOException("Unsupported ABX event " + event);
            }
        }
        if (!started || !ended || roots.isEmpty()
                || in.available() != 0) {
            throw new IOException("Truncated ABX data");
        }
        if (roots.size() == 1) {
            doc.appendChild(roots.get(0));
        } else {
            Element wrapper = doc.createElement("abx-root");
            for (Element root : roots) {
                wrapper.appendChild(root);
            }
            doc.appendChild(wrapper);
        }
        return doc;
    }

    private static String readName(DataInputStream in,
                                   List<String> interned,
                                   Limits limits,
                                   int type) throws IOException {
        if (type == TYPE_STRING_INTERNED) {
            return readInterned(in, interned, limits);
        }
        if (type == TYPE_STRING) {
            return in.readUTF();
        }
        throw new IOException("Unsupported ABX name type " + type);
    }

    private static String readInterned(DataInputStream in,
                                       List<String> interned,
                                       Limits limits)
            throws IOException {
        int id = in.readUnsignedShort();
        if (id == 0xFFFF) {
            if (interned.size() >= MAX_INTERNED_STRINGS) {
                throw new IOException(
                        "Too many ABX interned strings");
            }
            String value = in.readUTF();
            limits.internedChars += value.length();
            if (limits.internedChars > MAX_INTERNED_CHARS) {
                throw new IOException(
                        "ABX interned strings are too large");
            }
            interned.add(value);
            return value;
        }
        if (id >= interned.size()) {
            throw new IOException("Bad ABX interned string id");
        }
        return interned.get(id);
    }

    private static String readValue(DataInputStream in,
                                    List<String> interned,
                                    Limits limits,
                                    int type) throws IOException {
        switch (type) {
            case TYPE_NULL:
                return "null";
            case TYPE_STRING:
                return in.readUTF();
            case TYPE_STRING_INTERNED:
                return readInterned(in, interned, limits);
            case TYPE_INT:
                return String.valueOf(in.readInt());
            case TYPE_INT_HEX:
                return Integer.toHexString(in.readInt());
            case TYPE_LONG:
                return String.valueOf(in.readLong());
            case TYPE_LONG_HEX:
                return Long.toHexString(in.readLong());
            case TYPE_FLOAT:
                return String.valueOf(in.readFloat());
            case TYPE_DOUBLE:
                return String.valueOf(in.readDouble());
            case TYPE_BOOLEAN_TRUE:
                return "true";
            case TYPE_BOOLEAN_FALSE:
                return "false";
            default:
                throw new IOException(
                        "Unsupported ABX value type " + type);
        }
    }
}
