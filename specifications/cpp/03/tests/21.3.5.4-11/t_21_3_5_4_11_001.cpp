#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string::iterator p = s.begin() + 1;
    s.insert(p, 'X');
    assert(s == "aXb");
    return 0;
}
