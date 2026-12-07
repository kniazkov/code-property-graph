#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.assign(3, 'x');
    assert(s == "xxx");
    return 0;
}
