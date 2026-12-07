#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(*s.rbegin() == 'c');
    return 0;
}
