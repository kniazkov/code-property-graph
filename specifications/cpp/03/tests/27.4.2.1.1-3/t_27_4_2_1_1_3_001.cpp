#include <cstring>
#include <ios>
#include <string>

int main() {
    std::string m = "hello";
    std::ios_base::failure f(m);
    return (std::strncmp(f.what(), m.c_str(), m.size()) == 0) ? 0 : 1;
}
