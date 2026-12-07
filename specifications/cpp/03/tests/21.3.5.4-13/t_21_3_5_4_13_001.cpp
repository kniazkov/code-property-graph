#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string::iterator p = s.begin() + 1;
    s.insert(p, 2, 'X');
    assert(s == "aXXb");
    return 0;
}
