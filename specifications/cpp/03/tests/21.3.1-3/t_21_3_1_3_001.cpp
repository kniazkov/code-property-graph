#include <cassert>
#include <string>

int main() {
    std::string base("abcdef");
    std::string s(base, 2, 3);
    assert(s == "cde");
    return 0;
}
