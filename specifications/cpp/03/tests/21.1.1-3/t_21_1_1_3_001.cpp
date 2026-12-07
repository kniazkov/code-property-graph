#include <cassert>
#include <string>

template <class charT>
std::size_t len(const charT* s) {
    return std::char_traits<charT>::length(s);
}

int main() {
    assert(len("abc") == 3);
    return 0;
}
