#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.append("cd");
    assert(s == "abcd");
    return 0;
}
