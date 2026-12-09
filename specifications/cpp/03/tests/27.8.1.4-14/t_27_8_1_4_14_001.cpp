#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_seekpos.txt";
    {
        std::ofstream o(name);
        o << "abcdef";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    fb.pubseekpos(std::streampos(4), std::ios_base::in);
    int c = fb.sgetc();
    fb.close();
    std::remove(name);
    return (c == 'e') ? 0 : 1;
}
