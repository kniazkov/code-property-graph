#include <streambuf>

struct B : std::streambuf {
protected:
    int_type pbackfail(int_type) { return traits_type::eof(); }
};

int main() {
    B b;
    return (b.sungetc() == std::char_traits<char>::eof()) ? 0 : 1;
}
