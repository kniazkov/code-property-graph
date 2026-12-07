#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    std::string::iterator r = s.erase(s.begin() + 1);
    assert(s == "ac");
    assert(*r == 'c');
    return 0;
}
