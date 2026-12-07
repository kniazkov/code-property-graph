#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    std::string::iterator i = s.begin();
    std::string::reverse_iterator r = s.rbegin();
    assert(*i == 'a');
    assert(*r == 'c');
    return 0;
}
