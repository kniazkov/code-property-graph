#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(*s.begin() == 'a');
    return 0;
}
