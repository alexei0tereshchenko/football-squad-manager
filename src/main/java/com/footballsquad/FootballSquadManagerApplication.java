package com.footballsquad;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;

@SpringBootApplication
@Modulithic(sharedModules = "match")
public class FootballSquadManagerApplication {

	public static void main(String[] args) {
		SpringApplication.run(FootballSquadManagerApplication.class, args);
	}

}
