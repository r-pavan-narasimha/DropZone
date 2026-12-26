package com.dropzone.room.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

@Component
public class RoomNames {
    private static final String[] COLORS = {"Amber", "Indigo", "Jade", "Coral", "Violet", "Silver", "Teal", "Ruby"};
    private static final String[] ANIMALS = {"Otter", "Heron", "Lynx", "Owl", "Fox", "Finch", "Panda", "Wolf"};
    private final SecureRandom random = new SecureRandom();

    public String invitation() {
        char[] code = new char[5];
        for (int i = 0; i < code.length; i++) {
            code[i] = (char) ('A' + random.nextInt(26));
        }
        return new String(code);
    }

    public String displayName() {
        return COLORS[random.nextInt(COLORS.length)] + " " + ANIMALS[random.nextInt(ANIMALS.length)]
                + " " + (1000 + random.nextInt(9000));
    }
}
