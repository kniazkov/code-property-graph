template <typename T>
struct Holder {
    struct Inner { };
};

Holder<Missing>::Inner i;
