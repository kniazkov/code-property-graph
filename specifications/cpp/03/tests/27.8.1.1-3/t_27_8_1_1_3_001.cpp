#include <cstdio>
#include <fstream>

int main() {
    const char* name = "t_filebuf3.txt";
    std::filebuf fb;
    fb.open(name, std::ios_base::out);
    int c = fb.sgetc();
    fb.close();
    std::remove(name);
    return (c == std::char_traits<char>::eof()) ? 0 : 1;
}
