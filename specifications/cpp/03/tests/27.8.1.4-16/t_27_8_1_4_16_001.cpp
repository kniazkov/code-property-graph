#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_seekposret.txt";
    {
        std::ofstream o(name);
        o << "abcdef";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    std::streampos p = fb.pubseekpos(std::streampos(2), std::ios_base::in);
    fb.close();
    std::remove(name);
    return (p == std::streampos(2)) ? 0 : 1;
}
