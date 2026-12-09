#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_underflow.txt";
    {
        std::ofstream o(name);
        o << "a";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    int c = fb.sgetc();
    fb.close();
    std::remove(name);
    return (c == 'a') ? 0 : 1;
}
