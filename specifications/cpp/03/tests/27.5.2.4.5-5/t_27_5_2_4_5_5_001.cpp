#include <streambuf>

struct B : std::streambuf {
protected:
    int_type overflow(int_type c) { return traits_type::not_eof(c); }
};

int main() {
    B b;
    return (b.sputc('x') != std::char_traits<char>::eof()) ? 0 : 1;
}
