#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    int sync() { ++calls; return 0; }
};

int main() {
    B b;
    b.pubsync();
    return (b.calls == 1) ? 0 : 1;
}
