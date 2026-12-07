#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s[0] == 'a');
    assert(s.size() == 3);
    return 0;
}
