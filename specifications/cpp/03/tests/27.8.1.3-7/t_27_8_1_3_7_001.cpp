#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_closeret.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    std::filebuf* r = fb.close();
    std::remove(name);
    return (r == &fb) ? 0 : 1;
}
