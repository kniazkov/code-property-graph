#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    assert(s.substr(1, 3) == "bcd");
    return 0;
}
