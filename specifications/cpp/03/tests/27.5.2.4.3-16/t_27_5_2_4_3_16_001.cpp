#include <streambuf>

struct B : std::streambuf {
    char data[2];
    B() { data[0] = 'x'; data[1] = 'y'; }
protected:
    int_type underflow() {
        setg(data, data, data + 2);
        return traits_type::to_int_type(data[0]);
    }
};

int main() {
    B b;
    int c = b.sbumpc();
    return (c == 'x' && b.sgetc() == 'y') ? 0 : 1;
}
