#include <ostream>
#include <streambuf>

struct FailBuf : std::streambuf {
protected:
    int_type overflow(int_type) { return traits_type::eof(); }
};

int main() {
    FailBuf buf;
    std::ostream os(&buf);
    os.put('x');
    return (os.rdstate() & std::ios_base::badbit) ? 0 : 1;
}
