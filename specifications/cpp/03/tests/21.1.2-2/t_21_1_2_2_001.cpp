#include <cassert>
#include <string>

int main() {
    typedef std::char_traits<char> T;
    T::int_type e = T::eof();
    assert(T::eq_int_type(e, T::eof()));
    assert(!T::eq_int_type(T::to_int_type('a'), e));
    return 0;
}
