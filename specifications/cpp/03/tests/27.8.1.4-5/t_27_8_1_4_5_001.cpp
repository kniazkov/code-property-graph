#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_pbackfail.txt";
    {
        std::ofstream o(name);
        o << "ab";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    fb.sbumpc();
    int c = fb.sputbackc('a');
    fb.close();
    std::remove(name);
    return (c == 'a') ? 0 : 1;
}
