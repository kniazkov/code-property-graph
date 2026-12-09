#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_filebuf5.txt";
    {
        std::ofstream o(name);
        o << "abc";
    }
    std::ifstream i(name);
    std::string s;
    i >> s;
    std::remove(name);
    return (s == "abc") ? 0 : 1;
}
