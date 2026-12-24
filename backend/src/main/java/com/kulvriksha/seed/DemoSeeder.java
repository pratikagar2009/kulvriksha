package com.kulvriksha.seed;

import com.kulvriksha.config.AppProperties;
import com.kulvriksha.person.*;
import com.kulvriksha.user.Role;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Seeds the example Agarwal family when APP_SEED_DEMO=true and the database is empty. */
@Slf4j
@Component
@Profile("dev") // its owner phone becomes an admin, so never outside development
@RequiredArgsConstructor
public class DemoSeeder implements ApplicationRunner {
    private final AppProperties props;
    private final PersonRepository persons;
    private final UserRepository users;
    private final FamilyLinker linker;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!props.seed().demo() || persons.count() > 0) return;
        String[] owner = props.seed().ownerName().trim().split("\\s+", 2);

        User admin = new User();
        admin.setPhone(props.seed().ownerPhone());
        admin.setRole(Role.ADMIN);
        admin = users.save(admin);
        Long by = admin.getId();

        Person dadaji = p("Dadaji", "Agarwal", Gender.MALE, null, null, by);
        dadaji.setPlaceholder(true);
        Person dadiji = p("Dadiji", "Agarwal", Gender.FEMALE, null, null, by);
        dadiji.setPlaceholder(true);
        Person manoj = p("Manoj", "Agarwal", Gender.MALE, false, null, by);
        Person santosh = p("Santosh", "Agarwal", Gender.FEMALE, true, null, by);
        Person me = p(owner[0], owner.length > 1 ? owner[1] : "Agarwal", Gender.MALE, true, props.seed().ownerPhone(), by);
        Person priya = p("Priya", "Agarwal", Gender.FEMALE, true, "+919876543211", by);
        Person piyush = p("Piyush", "Agarwal", Gender.MALE, true, "+919876543212", by);
        Person sanjay = p("Sanjay", "Agarwal", Gender.MALE, true, null, by);
        Person anju = p("Anju", "Agarwal", Gender.FEMALE, true, null, by);
        Person vishnu = p("Vishnu", "Agarwal", Gender.MALE, true, null, by);
        Person kanupriya = p("Kanupriya", "Vijayvargiya", Gender.FEMALE, true, null, by);
        Person siddhartha = p("Siddhartha", "Agarwal", Gender.MALE, true, null, by);
        persons.flush();

        linker.addSpouse(dadaji.getId(), dadiji.getId(), by);
        for (Person son : new Person[]{sanjay, manoj, vishnu}) {
            linker.addParent(dadaji.getId(), son.getId(), by);
            linker.addParent(dadiji.getId(), son.getId(), by);
        }
        linker.addSpouse(manoj.getId(), santosh.getId(), by);
        linker.addSpouse(sanjay.getId(), anju.getId(), by);
        linker.addSpouse(vishnu.getId(), kanupriya.getId(), by);
        for (Person c : new Person[]{me, priya, piyush}) {
            linker.addParent(manoj.getId(), c.getId(), by);
            linker.addParent(santosh.getId(), c.getId(), by);
        }
        linker.addParent(vishnu.getId(), siddhartha.getId(), by);
        linker.addParent(kanupriya.getId(), siddhartha.getId(), by);

        admin.setPersonId(me.getId());
        users.save(admin);
        log.info("Seeded demo family. Log in with {} (OTP is printed in the log in dev mode).", props.seed().ownerPhone());
    }

    private Person p(String first, String last, Gender g, Boolean living, String phone, Long by) {
        Person p = new Person();
        p.setFirstName(first);
        p.setLastName(last);
        p.setGender(g);
        p.setLiving(living);
        p.setPhone(phone);
        p.setCreatedBy(by);
        return persons.save(p);
    }
}
