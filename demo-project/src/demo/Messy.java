package demo;

import cn.demo.LocalType;

import java.util.List;

import com.example.Service;

import javax.annotation.Nullable;

import org.junit.Test;

public class Messy {

    private int count;

    public void run(List<String> items, @Nullable Service service) {
        if (count > 0) {
            count++;
        }
        for (String item : items) {
            System.out.println(item);
        }
    }

}
