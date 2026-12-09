#include <cstring>
#include <ios>
#include <string>

int main() {
    std::ios_base::failure f(std::string("abc"));
    return (std::strncmp(f.what(), "abc", 3) == 0) ? 0 : 1;
}
