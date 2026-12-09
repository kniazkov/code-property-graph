#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_uflow.txt";
    {
        std::ofstream o(name);
        o << "ab";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in);
    int c = fb.sbumpc();
    fb.close();
    std::remove(name);
    return (c == 'a') ? 0 : 1;
}
