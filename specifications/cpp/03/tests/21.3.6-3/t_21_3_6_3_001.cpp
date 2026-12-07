#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s.data()[0] == 'a');
    std::string e;
    assert(e.data() != 0);
    return 0;
}
