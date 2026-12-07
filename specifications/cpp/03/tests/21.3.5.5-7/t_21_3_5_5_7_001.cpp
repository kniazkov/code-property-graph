#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    s.erase(s.begin() + 1, s.begin() + 2);
    assert(s == "ac");
    return 0;
}
