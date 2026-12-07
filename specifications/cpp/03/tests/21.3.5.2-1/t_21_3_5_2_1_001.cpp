#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.append(std::string("cd"));
    assert(s == "abcd");
    return 0;
}
