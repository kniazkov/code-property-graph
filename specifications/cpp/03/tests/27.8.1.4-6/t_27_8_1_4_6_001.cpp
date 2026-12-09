#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_pbackfail2.txt";
    {
        std::ofstream o(name);
        o << "ab";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    int c = fb.sungetc();
    fb.close();
    std::remove(name);
    return (c == std::char_traits<char>::eof()) ? 0 : 1;
}
