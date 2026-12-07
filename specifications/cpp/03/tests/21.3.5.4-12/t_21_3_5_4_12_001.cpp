#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string::iterator p = s.begin() + 1;
    std::string::iterator r = s.insert(p, 'X');
    assert(*r == 'X');
    return 0;
}
