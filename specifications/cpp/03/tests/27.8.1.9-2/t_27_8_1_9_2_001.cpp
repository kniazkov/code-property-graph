#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_ofc.txt";
    {
        std::ofstream o(name);
        o << "v";
    }
    std::ifstream i(name);
    std::string s;
    i >> s;
    std::remove(name);
    return (s == "v") ? 0 : 1;
}
