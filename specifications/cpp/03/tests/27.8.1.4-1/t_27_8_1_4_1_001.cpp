#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_showmanyc.txt";
    {
        std::ofstream o(name);
        o << "abc";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    std::streamsize n = fb.in_avail();
    fb.close();
    std::remove(name);
    return (n >= 0) ? 0 : 1;
}
