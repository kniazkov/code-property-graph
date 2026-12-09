#include <cstdio>
#include <fstream>
#include <string>

int main() {
    const char* name = "t_ifc.txt";
    {
        std::ofstream o(name);
        o << "hi";
    }
    std::ifstream in(name);
    std::string s;
    in >> s;
    std::ifstream bad("no_such_file_xyz.txt");
    std::remove(name);
    return (s == "hi" && bad.fail()) ? 0 : 1;
}
