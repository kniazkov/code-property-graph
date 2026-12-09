#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_ofs.txt";
    {
        std::ofstream o(name);
        o << "out";
    }
    std::ifstream i(name);
    std::string s;
    i >> s;
    std::remove(name);
    return (s == "out") ? 0 : 1;
}
