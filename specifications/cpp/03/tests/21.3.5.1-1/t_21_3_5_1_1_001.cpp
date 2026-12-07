#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s += std::string("cd");
    assert(s == "abcd");
    return 0;
}
