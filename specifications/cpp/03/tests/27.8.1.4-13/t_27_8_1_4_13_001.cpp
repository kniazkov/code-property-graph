#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_seekoffret.txt";
    {
        std::ofstream o(name);
        o << "abcdef";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    std::streampos p = fb.pubseekoff(3, std::ios_base::beg, std::ios_base::in);
    fb.close();
    std::remove(name);
    return (p == std::streampos(3)) ? 0 : 1;
}
