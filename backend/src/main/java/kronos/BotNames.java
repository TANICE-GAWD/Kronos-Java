package kronos;

final class BotNames {
    static final String[] indianNames = {
        "rahul","priya","amit","neha","rohit","ananya","vikram","deepika","sanjay","pooja","arjun","shruti",
        "karan","isha","rishi","sneha","kabir","aditi","vijay","meera","ajay","tanvi","manish","divya","raj",
        "swati","vivek","riya","anil","komal","abhishek","kajal","varun","kavya","rohan","nisha","suresh",
        "aarti","sameer","nehal","akash","shreya","siddharth","kiran","alok","harish","pallavi","yash","tanu",
        "nitin","sapna","pankaj","reema","sunil","monika","deepak","kirti","lalit","shalini","tarun","payal",
        "gaurav","mamta","rajesh","richa","manoj","jyoti","sandeep","sheetal","preeti","ashok","anjali",
        "vinay","rekha","arvind","savita","poonam","dev","sonal","nakul","ritika","madhav","anita","raghav",
        "priyanka","mayank","rashmi","harshal","shilpa","nikhil","sonam","kartik","kareena","vaibhav",
        "katrina","pranav","alia","rishabh","shraddha","dhruv","janhvi","ayush","sara","ishaan","anushka",
        "aditya","kriti","chetan","kiara","tushar","parineeti","piyush","sonakshi","aman","ileana","aniket",
        "jacqueline","sourabh","nargis","abshay","bipasa","mallika","uday","ameesha","hritik","susmita",
        "ranbir","aishwarya","saif","karishma","madhuri","govinda","juhi","anil_kapoor","raveena",
        "sunny_deol","karina","bobby_deol","twinkle","suniel_shetty","shilpa_shetty","akshaye_khanna","tabu",
        "manisha","urmila",
    };
    static final String[] englishNames = {
        "john","emily","michael","sarah","david","jessica","james","ashley","robert","amanda","william",
        "brittany","joseph","megan","charles","stephanie","thomas","elizabeth","christopher","heather",
        "daniel","nicole","matthew","melissa","donald","amber","mark","rachel","paul","danielle","steven",
        "samantha","andrew","tiffany","kevin","kayla","brian","courtney","george","justin","richard","edward",
        "laura","ronald","timothy","karen","jason","nancy","jeffrey","lisa","ryan","betty","gary","dorothy",
        "jacob","sandra","nicholas","eric","kimberly","stephen","donna","jonathan","carol","larry","michelle",
        "scott","brandon","helen","frank","benjamin","deborah","gregory","samuel","rebecca","raymond",
        "sharon","patrick","alexander","cynthia","jack","kathleen","dennis","amy","jerry","shirley","tyler",
        "angela","aaron","henry","anna","douglas","brenda","peter","pamela","jose","walter","emma","kyle",
        "katherine","harold","christine","carl","debra","arthur","gerald","carolyn","roger","janet","keith",
        "maria","jeremy","lawrence","frances","terry","joyce","albert","evelyn","sean","joan","christian",
        "kelly","christina","billy","lauren","bruce","victoria","ralph","judith","roy","cheryl","eugene",
        "wayne","alice","louis","ann",
    };
    static final String[] hollywoodNames = {
        "jacksparrow","tonystark","lukeskywalker","harrypotter","neo_matrix","joker","brucewayne",
        "peterparker","indiana_jones","terminator","forrest_gump","marty_mcfly","dominic_toretto","john_wick",
        "walter_white","tyler_durden","han_solo","darth_vader","katniss_everdeen","sherlock_holmes",
        "james_bond","optimus_prime","bilbo_baggins","gandalf","captain_america","thor","wolverine",
        "lara_croft","robocop","maximus","aragorn","legolas","frodo","saruman","gollum","sauron","elrond",
        "gimli","ironman","spiderman","hulk","blackwidow","hawkeye","doctorstrange","blackpanther","antman",
        "starlord","gamora","groot","rocket_raccoon","thanos","loki","deadpool","magneto","prof_x","cyclops",
        "storm","jean_grey","beast","mystique","blade","ghostrider","morbius","venom","carnage","sandman",
        "doc_ock","green_goblin","electro","daredevil","punisher","electra","bullseye","kingpin","luke_cage",
        "iron_fist","jessica_jones","john_constantine","rorschach","dr_manhattan","nite_owl","silk_spectre",
        "ozymandias","comedian","v_for_vendetta","guy_fawkes","pennywise","freddy_krueger","jason_voorhees",
        "michael_myers","leatherface","chucky","pinhead","jigsaw","xenomorph","predator","godzilla",
        "king_kong","frankenstein",
    };
    static final String[] animeNames = {
        "goku","naruto","luffy","sasuke","light_yagami","ichigo","deku","tanjiro","eren_yeager","itachi",
        "gojo_satoru","killua","zoro","saitama","kakashi","edward_elric","lelouch","kaneki","ryuk","asta",
        "levi","midoriya","nezuko","mikasa","vegeta","hisoka","madara","gaara","ash_ketchum","yugi","gon",
        "kurapika","leorio","natsu","lucy","gray","erza","happy","gajeel","laxus","all_might","bakugo",
        "todoroki","uraraka","iida","shigaraki","dabi","toga","all_for_one","hawks","shinji","asuka","rei",
        "kaworu","gendo","misato","ritsuko","kaji","mari","penpen","zenitsu","inosuke","kanao","genya",
        "muzan","kokushibo","douma","akaza",
    };
    static final String[] bollywoodNames = {
        "raj_ddlj","kabir_singh","baburao","circuit","gabbar_singh","chulbul_pandey","mogambo","singham",
        "raees","don_srk","krrish","munnabhai","pk_alien","bajirao","barfi","rancho","kancha_cheena",
        "shahenshah","shakaal","crime_master_gogo","rowdy_rathore","sardar_khan","faizal_khan","bhallaladeva",
        "baahubali","pushpa_raj","rocky_bhai","salaar","devdas","muthu","babu_bhaiya","shyam_hera_pheri",
        "raju_hera_pheri","anuradha_laxmi","totla_tiwari","kachra_seth","khadak_singh","nanji_bhai","kabira",
        "ghanshyam","choocha","hunny","lali","zafar","bholi_punjaban","pandit_ji","mcafee","sher_singh",
        "chatur_silencer","millimetre","virus_sahasrabuddhe","farhan","raju_rastogi","joy_lobo",
        "suhas_tandon","rancho_original","shambhu","mishra_ji","dubey_ji","sharma_ji",
    };

    static String get(int i) {
        int idx = i - 1;
        int cycle = idx / 10;
        int category = idx % 10;
        String base;
        int nameIdx;
        String[] pool;
        if (category <= 2) {
            nameIdx = cycle * 3 + category;
            pool = indianNames;
        } else if (category <= 5) {
            nameIdx = cycle * 3 + (category - 3);
            pool = englishNames;
        } else if (category <= 7) {
            nameIdx = cycle * 2 + (category - 6);
            pool = hollywoodNames;
        } else if (category == 8) {
            nameIdx = cycle;
            pool = animeNames;
        } else {
            nameIdx = cycle;
            pool = bollywoodNames;
        }
        base = pool[nameIdx % pool.length];
        if (nameIdx >= pool.length) base = base + (nameIdx / pool.length + 1);
        return base;
    }
}

