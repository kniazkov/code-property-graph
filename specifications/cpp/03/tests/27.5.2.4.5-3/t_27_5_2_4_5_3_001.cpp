#include <streambuf>

struct B : std::streambuf {
    char out[4];
    int n;
    B() : n(0) {}
protected:
    int_type overflow(int_type c) {
        if (!traits_type::eq_int_type(c, traits_type::eof())) {
            out[n++] = traits_type::to_char_type(c);
        }
        return traits_type::not_eof(c);
    }
};

int main() {
    B b;
    b.sputc('a');
    b.sputc('b');
    return (b.n == 2 && b.out[0] == 'a' && b.out[1] == 'b') ? 0 : 1;
}
