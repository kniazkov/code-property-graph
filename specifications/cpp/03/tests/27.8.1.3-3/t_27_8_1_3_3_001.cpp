#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_ate.txt";
    {
        std::ofstream o(name);
        o << "abc";
    }
    std::filebuf fb;
    fb.open(name, std::ios_base::in | std::ios_base::out | std::ios_base::ate);
    fb.sputc('d');
    fb.close();
    std::ifstream i(name);
    std::string s;
    i >> s;
    std::remove(name);
    return (s == "abcd") ? 0 : 1;
}
