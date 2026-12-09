#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_seekoff.txt";
    {
        std::ofstream o(name);
        o << "abcdef";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    std::streampos p = fb.pubseekoff(2, std::ios_base::beg, std::ios_base::in);
    int c = fb.sgetc();
    fb.close();
    std::remove(name);
    return (p == std::streampos(2) && c == 'c') ? 0 : 1;
}
